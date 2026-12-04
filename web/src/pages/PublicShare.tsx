import { useState } from 'react';
import { useParams } from 'react-router-dom';
import { useQuery } from '@tanstack/react-query';
import { Download, Eye, Lock, ShieldAlert } from 'lucide-react';
import { api, ApiError, errorMessage } from '../services/api';
import type { DownloadUrl } from '../types';
import { PublicHeader } from '../components/layout/PublicLayout';
import { FileIcon } from '../components/common/FileIcon';
import { Loading } from '../components/common/Spinner';
import { TextPreview } from '../components/common/TextPreview';
import { formatBytes, formatDate, fileKind } from '../utils/format';

interface Info { fileName: string | null; sizeBytes: number; mimeType: string | null; requiresPassword: boolean; expiresAt: string | null; sharedBy: string | null; available: boolean; unavailableReason: string | null }

const reasons: Record<string, string> = {
  LINK_REVOKED: 'The owner turned off this link.',
  LINK_EXPIRED: 'This link has expired.',
  LINK_DOWNLOAD_LIMIT: 'This link reached its download limit.',
  FILE_UNAVAILABLE: 'This file is no longer available.',
  FILE_QUARANTINED: 'This file was blocked by our malware scan.',
  SCAN_PENDING: 'This file is still being checked for malware. Try again in a minute.',
};
const previewable = new Set(['image', 'pdf', 'video', 'audio', 'text']);

export default function PublicShare() {
  const { token = '' } = useParams();
  const [password, setPassword] = useState('');
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);
  const [preview, setPreview] = useState<string | null>(null);
  const info = useQuery({ queryKey: ['public-share', token], queryFn: () => api<Info>(`/public/shares/${encodeURIComponent(token)}`, { auth: false }), retry: false });

  const go = async (disposition: 'attachment' | 'inline') => {
    setBusy(true);
    setError('');
    try {
      const r = await api<DownloadUrl>(`/public/shares/${encodeURIComponent(token)}/download`, { method: 'POST', auth: false, body: { password: password || null, disposition } });
      if (disposition === 'inline') setPreview(r.url);
      else window.location.assign(r.url);
    } catch (e) {
      setError(e instanceof ApiError && e.code in reasons ? reasons[e.code] : errorMessage(e));
      if (e instanceof ApiError && e.status === 410) void info.refetch();
    } finally {
      setBusy(false);
    }
  };

  const d = info.data;
  const kind = d?.mimeType ? fileKind(d.mimeType, d.fileName ?? '') : 'other';
  return (
    <div className="min-h-screen bg-slate-50">
      <PublicHeader />
      <main className="mx-auto max-w-xl px-4 py-12">
        {info.isLoading ? <Loading /> : !d ? (
          <div className="card p-8 text-center"><ShieldAlert className="mx-auto h-10 w-10 text-slate-400" /><p className="mt-3 font-medium text-navy-900">Link not found</p><p className="text-sm text-slate-500">Check that you copied the whole link.</p></div>
        ) : !d.fileName ? (
          <div className="card p-8 text-center"><ShieldAlert className="mx-auto h-10 w-10 text-slate-400" /><p className="mt-3 font-medium text-navy-900">Link unavailable</p><p className="text-sm text-slate-500">{reasons[d.unavailableReason ?? ''] ?? 'This link is not available.'}</p></div>
        ) : (
          <div className="card p-8">
            <div className="flex items-center gap-4">
              <FileIcon mime={d.mimeType} name={d.fileName} className="h-12 w-12" />
              <div className="min-w-0">
                <p className="truncate text-lg font-semibold text-navy-900" title={d.fileName}>{d.fileName}</p>
                <p className="text-sm text-slate-500">{formatBytes(d.sizeBytes)}{d.sharedBy && ` · shared by ${d.sharedBy}`}</p>
                {d.expiresAt && <p className="text-xs text-slate-400">Link expires {formatDate(d.expiresAt, true)}</p>}
              </div>
            </div>
            {!d.available ? (
              <p className="mt-6 rounded-lg bg-amber-50 px-3 py-2 text-sm text-amber-800">{reasons[d.unavailableReason ?? ''] ?? 'Not available right now.'}</p>
            ) : (
              <form className="mt-6 space-y-3" onSubmit={(e) => { e.preventDefault(); void go('attachment'); }}>
                {d.requiresPassword && (
                  <div>
                    <label className="label flex items-center gap-1" htmlFor="pw"><Lock className="h-3.5 w-3.5" /> This link is password protected</label>
                    <input id="pw" type="password" className="input" value={password} onChange={(e) => setPassword(e.target.value)} autoComplete="off" required />
                  </div>
                )}
                {error && <p className="text-sm text-red-600" role="alert">{error}</p>}
                <div className="flex gap-2">
                  <button className="btn-primary flex-1 py-2.5" disabled={busy}><Download className="h-4 w-4" /> Download</button>
                  {previewable.has(kind) && <button type="button" className="btn-secondary" disabled={busy || (d.requiresPassword && !password)} onClick={() => void go('inline')}><Eye className="h-4 w-4" /> Preview</button>}
                </div>
              </form>
            )}
            {preview && (
              <div className="mt-6 overflow-hidden rounded-lg border border-slate-200 bg-slate-100">
                {kind === 'image' ? <img src={preview} alt={d.fileName} className="mx-auto max-h-[60vh]" />
                  : kind === 'video' ? <video src={preview} controls className="w-full" />
                  : kind === 'audio' ? <audio src={preview} controls className="w-full" />
                  : kind === 'pdf' ? <iframe src={preview} title={d.fileName} className="h-[60vh] w-full bg-white" />
                  : <TextPreview url={preview} title={d.fileName} className="max-h-[60vh] min-h-32" />}
              </div>
            )}
          </div>
        )}
        <p className="mt-6 text-center text-xs text-slate-500">Files shared through CloudVault are scanned for malware. Only open files from people you trust.</p>
      </main>
    </div>
  );
}
