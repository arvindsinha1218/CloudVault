import { useState } from 'react';
import { CheckCircle2, ChevronDown, ChevronUp, RotateCw, X, AlertCircle } from 'lucide-react';
import { useUploads, isRetryable } from '../../store/uploads';
import { FileIcon } from '../common/FileIcon';
import { Spinner } from '../common/Spinner';
import { formatBytes } from '../../utils/format';

const label: Record<string, string> = {
  queued: 'Waiting…', hashing: 'Preparing…', uploading: 'Uploading', completing: 'Verifying…', done: 'Uploaded',
  error: 'Failed', cancelled: 'Cancelled',
};

/** Upload queue with progress, retry and clear failure reasons. */
export function UploadPanel() {
  const { items, retry, cancel, clearFinished } = useUploads();
  const [collapsed, setCollapsed] = useState(false);
  if (!items.length) return null;
  const active = items.filter((i) => ['queued', 'hashing', 'uploading', 'completing'].includes(i.status)).length;
  const failed = items.filter((i) => i.status === 'error').length;
  return (
    <div className="fixed bottom-4 right-4 z-40 w-[calc(100%-2rem)] max-w-sm overflow-hidden rounded-xl border border-slate-200 bg-white shadow-xl" aria-live="polite">
      <div className="flex items-center gap-2 bg-navy-900 px-4 py-2.5 text-sm text-white">
        <span className="flex-1 font-medium">
          {active ? `Uploading ${active} item${active > 1 ? 's' : ''}` : failed ? `${failed} upload${failed > 1 ? 's' : ''} failed` : 'Uploads complete'}
        </span>
        <button onClick={() => setCollapsed((c) => !c)} aria-label={collapsed ? 'Expand uploads' : 'Collapse uploads'}>
          {collapsed ? <ChevronUp className="h-4 w-4" /> : <ChevronDown className="h-4 w-4" />}
        </button>
        {!active && (
          <button onClick={clearFinished} aria-label="Close upload panel"><X className="h-4 w-4" /></button>
        )}
      </div>
      {!collapsed && (
        <ul className="max-h-72 divide-y divide-slate-100 overflow-y-auto">
          {items.map((i) => (
            <li key={i.id} className="px-4 py-2.5">
              <div className="flex items-center gap-3">
                <FileIcon mime={i.file.type} name={i.file.name} />
                <div className="min-w-0 flex-1">
                  <p className="truncate text-sm font-medium text-slate-800">{i.file.name}</p>
                  <p className={i.status === 'error' ? 'text-xs text-red-600' : 'text-xs text-slate-500'}>
                    {i.status === 'error' ? i.error : `${label[i.status]}${i.status === 'uploading' ? ` · ${i.progress}%` : ''} · ${formatBytes(i.file.size)}${i.newVersion && i.status === 'done' ? ' · new version' : ''}`}
                  </p>
                </div>
                {['hashing', 'completing', 'queued'].includes(i.status) && <Spinner className="h-4 w-4" />}
                {i.status === 'done' && <CheckCircle2 className="h-5 w-5 text-teal-600" />}
                {i.status === 'error' && !isRetryable(i) && <AlertCircle className="h-5 w-5 text-red-500" />}
                {isRetryable(i) && (
                  <button className="btn-ghost p-1" onClick={() => retry(i.id)} aria-label={`Retry ${i.file.name}`} title="Retry">
                    <RotateCw className="h-4 w-4" />
                  </button>
                )}
                {['queued', 'hashing', 'uploading'].includes(i.status) && (
                  <button className="btn-ghost p-1" onClick={() => cancel(i.id)} aria-label={`Cancel ${i.file.name}`} title="Cancel">
                    <X className="h-4 w-4" />
                  </button>
                )}
              </div>
              {i.status === 'uploading' && (
                <div className="mt-2 h-1 overflow-hidden rounded-full bg-slate-200">
                  <div className="h-full bg-teal-500 transition-all" style={{ width: `${i.progress}%` }} />
                </div>
              )}
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}
