import { useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { RotateCcw, Trash2 } from 'lucide-react';
import { api, errorMessage } from '../services/api';
import type { FileItem, FolderItem } from '../types';
import { Loading } from '../components/common/Spinner';
import { EmptyState } from '../components/common/EmptyState';
import { ConfirmDialog } from '../components/common/ConfirmDialog';
import { FileIcon, FolderIcon } from '../components/common/FileIcon';
import { useAuth, canWrite } from '../store/auth';
import { toast } from '../store/ui';
import { formatBytes, formatDate } from '../utils/format';

type Target = { kind: 'file' | 'folder'; id: string; name: string } | { kind: 'all' };

export default function Trash() {
  const qc = useQueryClient();
  const writable = canWrite(useAuth((s) => s.tenant));
  const [confirm, setConfirm] = useState<Target | null>(null);
  const { data, isLoading } = useQuery({
    queryKey: ['drive', 'trash'],
    queryFn: () => api<{ folders: FolderItem[]; files: FileItem[]; retentionDays: number }>('/drive/trash'),
  });
  const done = () => {
    void qc.invalidateQueries({ queryKey: ['drive'] });
    void qc.invalidateQueries({ queryKey: ['usage'] });
  };
  const act = useMutation({
    mutationFn: (fn: () => Promise<unknown>) => fn(),
    onSuccess: done,
    onError: (e) => toast.error(errorMessage(e)),
  });
  const restore = (kind: 'file' | 'folder', id: string) =>
    act.mutate(() => api(kind === 'file' ? `/files/${id}/restore` : `/drive/folders/${id}/restore`, { method: 'POST' }), {
      onSuccess: () => toast.success('Restored'),
    });
  const purge = () => {
    if (!confirm) return;
    const call = confirm.kind === 'all' ? () => api('/drive/trash/empty', { method: 'POST' })
      : () => api(confirm.kind === 'file' ? `/files/${confirm.id}/permanent` : `/drive/folders/${confirm.id}/permanent`, { method: 'DELETE' });
    act.mutate(call, { onSuccess: () => { toast.success('Deleted forever'); setConfirm(null); } });
  };
  const empty = !data?.folders.length && !data?.files.length;
  const totalBytes = (data?.files ?? []).reduce((s, f) => s + f.sizeBytes, 0);

  return (
    <div className="p-4 lg:p-6">
      <div className="mb-2 flex flex-wrap items-center justify-between gap-3">
        <h1 className="page-title">Trash</h1>
        {writable && !empty && <button className="btn-danger" onClick={() => setConfirm({ kind: 'all' })}><Trash2 className="h-4 w-4" /> Empty trash</button>}
      </div>
      {data && (
        <p className="mb-5 text-sm text-slate-500">
          Items in Trash still count toward your storage{totalBytes ? ` (${formatBytes(totalBytes)})` : ''} and are deleted forever after {data.retentionDays} days.
        </p>
      )}
      {isLoading ? <Loading /> : empty ? (
        <EmptyState icon={<Trash2 className="h-7 w-7" />} title="Trash is empty" description="Deleted files and folders stay here until your plan's retention ends." />
      ) : (
        <div className="card">
          <table className="w-full">
            <thead className="border-b border-slate-200">
              <tr>
                <th className="table-th">Name</th>
                <th className="table-th hidden sm:table-cell">Deleted</th>
                <th className="table-th hidden text-right sm:table-cell">Size</th>
                <th className="table-th text-right">Actions</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-100">
              {data?.folders.map((f) => (
                <tr key={f.id}>
                  <td className="table-td"><span className="flex items-center gap-3"><FolderIcon /> {f.name}</span></td>
                  <td className="table-td hidden text-slate-500 sm:table-cell">{formatDate(f.deletedAt)}</td>
                  <td className="table-td hidden text-right text-slate-500 sm:table-cell">—</td>
                  <td className="table-td"><RowActions writable={writable} onRestore={() => restore('folder', f.id)} onDelete={() => setConfirm({ kind: 'folder', id: f.id, name: f.name })} /></td>
                </tr>
              ))}
              {data?.files.map((f) => (
                <tr key={f.id}>
                  <td className="table-td"><span className="flex items-center gap-3"><FileIcon mime={f.mimeType} name={f.name} /> <span className="truncate">{f.name}</span></span></td>
                  <td className="table-td hidden text-slate-500 sm:table-cell">{formatDate(f.deletedAt)}</td>
                  <td className="table-td hidden text-right text-slate-500 sm:table-cell">{formatBytes(f.sizeBytes)}</td>
                  <td className="table-td"><RowActions writable={writable} onRestore={() => restore('file', f.id)} onDelete={() => setConfirm({ kind: 'file', id: f.id, name: f.name })} /></td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
      <ConfirmDialog
        open={!!confirm}
        danger
        busy={act.isPending}
        title={confirm?.kind === 'all' ? 'Empty trash?' : 'Delete forever?'}
        confirmLabel="Delete forever"
        message={confirm?.kind === 'all'
          ? 'Everything in Trash, including all retained versions, will be permanently deleted. This cannot be undone.'
          : <>"{confirm && 'name' in confirm ? confirm.name : ''}"{confirm?.kind === 'folder' ? ' and everything inside it' : ' and all its versions'} will be permanently deleted. This cannot be undone.</>}
        onConfirm={purge}
        onClose={() => setConfirm(null)}
      />
    </div>
  );
}

function RowActions({ writable, onRestore, onDelete }: { writable: boolean; onRestore: () => void; onDelete: () => void }) {
  if (!writable) return null;
  return (
    <div className="flex justify-end gap-1">
      <button className="btn-ghost py-1" onClick={onRestore}><RotateCcw className="h-4 w-4" /> <span className="hidden sm:inline">Restore</span></button>
      <button className="btn-ghost py-1 text-red-600" onClick={onDelete}><Trash2 className="h-4 w-4" /> <span className="hidden sm:inline">Delete forever</span></button>
    </div>
  );
}
