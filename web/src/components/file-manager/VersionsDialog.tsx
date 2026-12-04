import { useMutation, useQuery } from '@tanstack/react-query';
import { Modal } from '../common/Modal';
import { Loading } from '../common/Spinner';
import { api, errorMessage } from '../../services/api';
import { toast } from '../../store/ui';
import type { FileItem } from '../../types';
import { formatBytes, formatDate } from '../../utils/format';

interface Version { id: string; sizeBytes: number; mimeType: string; createdAt: string; createdBy: string | null }

export function VersionsDialog({ file, onClose, onChanged }: { file: FileItem; onClose: () => void; onChanged: () => void }) {
  const q = useQuery({ queryKey: ['versions', file.id], queryFn: () => api<Version[]>(`/files/${file.id}/versions`) });
  const restore = useMutation({
    mutationFn: (vid: string) => api(`/files/${file.id}/versions/${vid}/restore`, { method: 'POST' }),
    onSuccess: () => {
      toast.success('Version restored');
      onChanged();
      onClose();
    },
    onError: (e) => toast.error(errorMessage(e)),
  });
  return (
    <Modal open onClose={onClose} title={`Versions of "${file.name}"`}>
      <p className="mb-3 text-sm text-slate-500">
        Uploading a file with the same name in the same folder saves the previous copy here. Older versions count toward storage and are kept per your plan's retention.
      </p>
      <ul className="divide-y divide-slate-100 rounded-lg border border-slate-200">
        <li className="flex items-center gap-3 px-3 py-2.5 text-sm">
          <span className="badge bg-teal-100 text-teal-800">Current</span>
          <span className="flex-1">{formatDate(file.updatedAt, true)}</span>
          <span className="text-slate-500">{formatBytes(file.sizeBytes)}</span>
        </li>
        {q.isLoading && <li><Loading /></li>}
        {q.data?.map((v) => (
          <li key={v.id} className="flex items-center gap-3 px-3 py-2.5 text-sm">
            <span className="flex-1">{formatDate(v.createdAt, true)} {v.createdBy && <span className="text-slate-500">· {v.createdBy}</span>}</span>
            <span className="text-slate-500">{formatBytes(v.sizeBytes)}</span>
            {file.access === 'MEMBER' && (
              <button className="btn-secondary py-1" onClick={() => restore.mutate(v.id)} disabled={restore.isPending}>Restore</button>
            )}
          </li>
        ))}
        {q.data && !q.data.length && <li className="px-3 py-4 text-center text-sm text-slate-500">No previous versions</li>}
      </ul>
    </Modal>
  );
}
