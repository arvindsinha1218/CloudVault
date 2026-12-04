import { create } from 'zustand';
import { api, errorMessage, ApiError } from '../services/api';
import { queryClient } from '../app/queryClient';
import { sha256Hex } from '../utils/hash';

export type UploadStatus = 'queued' | 'hashing' | 'uploading' | 'completing' | 'done' | 'error' | 'cancelled';

export interface UploadItem {
  id: string;
  file: File;
  folderId: string | null;
  status: UploadStatus;
  progress: number;
  error?: string;
  errorCode?: string;
  uploadId?: string;
  newVersion?: boolean;
}

interface InitiateResponse {
  uploadId: string;
  fileId: string;
  uploadMode: 'SINGLE';
  uploadUrl: string;
  method: string;
  headers: Record<string, string>;
  expiresAt: string;
  newVersion: boolean;
}

interface UploadState {
  items: UploadItem[];
  enqueue: (files: FileList | File[], folderId: string | null) => void;
  retry: (id: string) => void;
  cancel: (id: string) => void;
  clearFinished: () => void;
}

const MAX_PARALLEL = 3;
const HASH_LIMIT = 256 * 1024 * 1024; // checksum files up to 256 MB in the browser
const xhrs = new Map<string, XMLHttpRequest>();
const NON_RETRYABLE = new Set(['STORAGE_QUOTA_EXCEEDED', 'FILE_TOO_LARGE', 'SUBSCRIPTION_RESTRICTED', 'FORBIDDEN', 'INVALID_NAME']);

export const useUploads = create<UploadState>((set, get) => {
  const patch = (id: string, p: Partial<UploadItem>) =>
    set((s) => ({ items: s.items.map((i) => (i.id === id ? { ...i, ...p } : i)) }));

  const pump = () => {
    const { items } = get();
    const active = items.filter((i) => ['hashing', 'uploading', 'completing'].includes(i.status)).length;
    items
      .filter((i) => i.status === 'queued')
      .slice(0, Math.max(0, MAX_PARALLEL - active))
      .forEach((i) => void run(i.id));
  };

  const put = (id: string, init: InitiateResponse, file: File) =>
    new Promise<void>((resolve, reject) => {
      const xhr = new XMLHttpRequest();
      xhrs.set(id, xhr);
      xhr.open(init.method, init.uploadUrl);
      Object.entries(init.headers ?? {}).forEach(([k, v]) => xhr.setRequestHeader(k, v));
      xhr.upload.onprogress = (e) => {
        if (e.lengthComputable) patch(id, { progress: Math.round((e.loaded / e.total) * 100) });
      };
      xhr.onload = () => {
        xhrs.delete(id);
        if (xhr.status >= 200 && xhr.status < 300) resolve();
        else reject(new ApiError(xhr.status, 'UPLOAD_FAILED', xhr.status === 403 ? 'Upload link expired. Retry to get a new one.' : `Upload failed (HTTP ${xhr.status})`));
      };
      xhr.onerror = () => {
        xhrs.delete(id);
        reject(new ApiError(0, 'NETWORK_ERROR', 'Network interrupted. Retry to resume.'));
      };
      xhr.onabort = () => {
        xhrs.delete(id);
        reject(new ApiError(0, 'CANCELLED', 'Cancelled'));
      };
      xhr.send(file);
    });

  const run = async (id: string) => {
    const item = get().items.find((i) => i.id === id);
    if (!item) return;
    try {
      let checksum: string | undefined;
      if (item.file.size <= HASH_LIMIT && item.file.size > 0) {
        patch(id, { status: 'hashing', progress: 0, error: undefined, errorCode: undefined });
        checksum = await sha256Hex(item.file);
      }
      if (get().items.find((i) => i.id === id)?.status === 'cancelled') return;
      patch(id, { status: 'uploading', progress: 0 });
      // The queue item id doubles as the idempotency key: retries resume the same upload session.
      const init = await api<InitiateResponse>('/uploads/initiate', {
        method: 'POST',
        idempotencyKey: id,
        body: {
          fileName: item.file.name,
          mimeType: item.file.type || undefined,
          sizeBytes: item.file.size,
          folderId: item.folderId,
          checksumSha256: checksum,
        },
      });
      patch(id, { uploadId: init.uploadId, newVersion: init.newVersion });
      await put(id, init, item.file);
      patch(id, { status: 'completing', progress: 100 });
      await api(`/uploads/${init.uploadId}/complete`, { method: 'POST' });
      patch(id, { status: 'done' });
      void queryClient.invalidateQueries({ queryKey: ['drive'] });
      void queryClient.invalidateQueries({ queryKey: ['usage'] });
    } catch (e) {
      if (get().items.find((i) => i.id === id)?.status === 'cancelled') return;
      const code = e instanceof ApiError ? e.code : 'ERROR';
      patch(id, { status: 'error', error: errorMessage(e), errorCode: code });
    } finally {
      pump();
    }
  };

  return {
    items: [],
    enqueue: (files, folderId) => {
      const list = Array.from(files).map<UploadItem>((file) => ({
        id: crypto.randomUUID(),
        file,
        folderId,
        status: 'queued',
        progress: 0,
      }));
      set((s) => ({ items: [...s.items, ...list] }));
      pump();
    },
    retry: (id) => {
      const item = get().items.find((i) => i.id === id);
      if (!item) return;
      // Session-level failures (size/checksum mismatch, expiry) need a fresh session → new idempotency key.
      const fresh = ['SIZE_MISMATCH', 'CHECKSUM_MISMATCH', 'UPLOAD_EXPIRED', 'IDEMPOTENCY_KEY_REUSED', 'UPLOAD_NOT_PENDING'].includes(item.errorCode ?? '');
      set((s) => ({
        items: s.items.map((i) =>
          i.id === id ? { ...i, id: fresh ? crypto.randomUUID() : i.id, status: 'queued', progress: 0, error: undefined } : i,
        ),
      }));
      pump();
    },
    cancel: (id) => {
      const item = get().items.find((i) => i.id === id);
      patch(id, { status: 'cancelled' });
      xhrs.get(id)?.abort();
      if (item?.uploadId) void api(`/uploads/${item.uploadId}/abort`, { method: 'POST' }).catch(() => undefined);
      pump();
    },
    clearFinished: () => set((s) => ({ items: s.items.filter((i) => !['done', 'cancelled'].includes(i.status)) })),
  };
});

export const isRetryable = (i: UploadItem) => i.status === 'error' && !NON_RETRYABLE.has(i.errorCode ?? '');

// Warn before leaving the page while uploads are running (interrupted uploads are cleaned up server-side).
window.addEventListener('beforeunload', (e) => {
  if (useUploads.getState().items.some((i) => ['hashing', 'uploading', 'completing', 'queued'].includes(i.status))) {
    e.preventDefault();
  }
});
