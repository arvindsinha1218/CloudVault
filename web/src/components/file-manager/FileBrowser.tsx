import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import {
  Download, Eye, FolderInput, History, Link2, Pencil, Star, StarOff, Trash2, Users2, FolderOpen, Info,
} from 'lucide-react';
import type { FileItem, FolderItem } from '../../types';
import { FileIcon, FolderIcon } from '../common/FileIcon';
import { ScanBadge } from '../common/Badges';
import { Menu, type MenuItem } from '../common/Menu';
import { PromptDialog } from '../common/PromptDialog';
import { ShareDialog } from './ShareDialog';
import { MoveDialog } from './MoveDialog';
import { VersionsDialog } from './VersionsDialog';
import { PreviewModal } from './PreviewModal';
import { DetailsDialog } from './DetailsDialog';
import { downloadFile } from './actions';
import { api, errorMessage } from '../../services/api';
import { useAuth, canWrite } from '../../store/auth';
import { useUi, toast } from '../../store/ui';
import { formatBytes, formatRelative, cx } from '../../utils/format';

type Dialog =
  | { kind: 'rename-file'; file: FileItem }
  | { kind: 'rename-folder'; folder: FolderItem }
  | { kind: 'share'; file: FileItem }
  | { kind: 'move-file'; file: FileItem }
  | { kind: 'move-folder'; folder: FolderItem }
  | { kind: 'versions'; file: FileItem }
  | { kind: 'preview'; file: FileItem }
  | { kind: 'details'; file: FileItem }
  | null;

interface Props {
  folders?: FolderItem[];
  files: FileItem[];
  onOpenFolder?: (id: string) => void;
  showOwner?: boolean;
  showWorkspace?: boolean;
  emptyState?: React.ReactNode;
}

export function FileBrowser({ folders = [], files, onOpenFolder, showOwner = true, showWorkspace = false, emptyState }: Props) {
  const tenant = useAuth((s) => s.tenant);
  const writable = canWrite(tenant);
  const view = useUi((s) => s.view);
  const qc = useQueryClient();
  const [dialog, setDialog] = useState<Dialog>(null);
  const refresh = () => {
    void qc.invalidateQueries({ queryKey: ['drive'] });
    void qc.invalidateQueries({ queryKey: ['usage'] });
  };

  const mutate = useMutation({
    mutationFn: (fn: () => Promise<unknown>) => fn(),
    onSuccess: refresh,
    onError: (e) => toast.error(errorMessage(e)),
  });

  const fileMenu = (f: FileItem): MenuItem[] => {
    const member = f.access === 'MEMBER';
    const ready = f.scanStatus === 'CLEAN';
    return [
      { label: 'Preview', icon: <Eye className="h-4 w-4" />, onClick: () => setDialog({ kind: 'preview', file: f }), disabled: !ready },
      { label: 'Download', icon: <Download className="h-4 w-4" />, disabled: !ready,
        onClick: () => downloadFile(f.id).then(refresh).catch((e) => toast.error(errorMessage(e))) },
      { label: 'Share', icon: <Link2 className="h-4 w-4" />, onClick: () => setDialog({ kind: 'share', file: f }), hidden: !member || !writable },
      { label: 'Rename', icon: <Pencil className="h-4 w-4" />, onClick: () => setDialog({ kind: 'rename-file', file: f }),
        hidden: member ? !writable : f.access !== 'EDIT' },
      { label: 'Move', icon: <FolderInput className="h-4 w-4" />, onClick: () => setDialog({ kind: 'move-file', file: f }), hidden: !member || !writable },
      { label: f.starred ? 'Remove from Starred' : 'Add to Starred', icon: f.starred ? <StarOff className="h-4 w-4" /> : <Star className="h-4 w-4" />,
        onClick: () => mutate.mutate(() => api(`/files/${f.id}`, { method: 'PATCH', body: { starred: !f.starred } })) },
      { label: 'Version history', icon: <History className="h-4 w-4" />, onClick: () => setDialog({ kind: 'versions', file: f }) },
      { label: 'Details', icon: <Info className="h-4 w-4" />, onClick: () => setDialog({ kind: 'details', file: f }) },
      { label: 'Move to Trash', icon: <Trash2 className="h-4 w-4" />, danger: true, hidden: !member || !writable,
        onClick: () => mutate.mutate(async () => {
          await api(`/files/${f.id}`, { method: 'DELETE' });
          toast.success(`"${f.name}" moved to Trash`);
        }) },
    ];
  };

  const folderMenu = (d: FolderItem): MenuItem[] => [
    { label: 'Open', icon: <FolderOpen className="h-4 w-4" />, onClick: () => onOpenFolder?.(d.id) },
    { label: 'Rename', icon: <Pencil className="h-4 w-4" />, onClick: () => setDialog({ kind: 'rename-folder', folder: d }), hidden: !writable },
    { label: 'Move', icon: <FolderInput className="h-4 w-4" />, onClick: () => setDialog({ kind: 'move-folder', folder: d }), hidden: !writable },
    { label: 'Move to Trash', icon: <Trash2 className="h-4 w-4" />, danger: true, hidden: !writable,
      onClick: () => mutate.mutate(async () => {
        await api(`/drive/folders/${d.id}`, { method: 'DELETE' });
        toast.success(`"${d.name}" and its contents moved to Trash`);
      }) },
  ];

  const openFile = (f: FileItem) => f.scanStatus === 'CLEAN' ? setDialog({ kind: 'preview', file: f }) : toast.info(f.scanStatus === 'PENDING' ? 'This file is still being security-scanned.' : 'This file was blocked by the security scan.');
  const onKey = (e: React.KeyboardEvent, fn: () => void) => {
    if (e.key === 'Enter') fn();
  };

  if (!folders.length && !files.length) return <>{emptyState}</>;

  return (
    <>
      {view === 'grid' ? (
        <div className="grid grid-cols-2 gap-3 sm:grid-cols-3 md:grid-cols-4 xl:grid-cols-6">
          {folders.map((d) => (
            <div key={d.id} tabIndex={0} role="button" aria-label={`Folder ${d.name}`}
              className="card group flex cursor-pointer items-center gap-2 p-3 hover:border-teal-300 focus:outline-none focus:ring-2 focus:ring-teal-500"
              onDoubleClick={() => onOpenFolder?.(d.id)} onClick={() => onOpenFolder?.(d.id)} onKeyDown={(e) => onKey(e, () => onOpenFolder?.(d.id))}>
              <FolderIcon />
              <span className="flex-1 truncate text-sm font-medium">{d.name}</span>
              <Menu items={folderMenu(d)} />
            </div>
          ))}
          {files.map((f) => (
            <div key={f.id} tabIndex={0} role="button" aria-label={`File ${f.name}`}
              className="card group flex cursor-pointer flex-col p-3 hover:border-teal-300 focus:outline-none focus:ring-2 focus:ring-teal-500"
              onDoubleClick={() => openFile(f)} onKeyDown={(e) => onKey(e, () => openFile(f))}>
              <div className="mb-3 flex h-24 items-center justify-center rounded-lg bg-slate-50">
                <FileIcon mime={f.mimeType} name={f.name} className="h-10 w-10" />
              </div>
              <div className="flex items-center gap-1">
                <span className="flex-1 truncate text-sm font-medium" title={f.name}>{f.name}</span>
                <Menu items={fileMenu(f)} />
              </div>
              <div className="mt-1 flex items-center gap-1.5 text-xs text-slate-500">
                {formatBytes(f.sizeBytes)} <ScanBadge status={f.scanStatus} />
                {f.shared && <Users2 className="h-3.5 w-3.5" aria-label="Shared" />}
                {f.starred && <Star className="h-3.5 w-3.5 fill-amber-400 text-amber-400" aria-label="Starred" />}
              </div>
            </div>
          ))}
        </div>
      ) : (
        <div className="card overflow-visible">
          <table className="w-full table-fixed">
            <thead className="border-b border-slate-200">
              <tr>
                <th className="table-th">Name</th>
                {showOwner && <th className="table-th hidden w-40 lg:table-cell">Owner</th>}
                {showWorkspace && <th className="table-th hidden w-40 lg:table-cell">Workspace</th>}
                <th className="table-th hidden w-36 sm:table-cell">Modified</th>
                <th className="table-th hidden w-24 text-right sm:table-cell">Size</th>
                <th className="table-th w-14"><span className="sr-only">Actions</span></th>
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-100">
              {folders.map((d) => (
                <tr key={d.id} tabIndex={0} className="cursor-pointer hover:bg-slate-50 focus:bg-teal-50 focus:outline-none"
                  onDoubleClick={() => onOpenFolder?.(d.id)} onKeyDown={(e) => onKey(e, () => onOpenFolder?.(d.id))}>
                  <td className="table-td">
                    <button className="flex max-w-full items-center gap-3 text-left" onClick={() => onOpenFolder?.(d.id)} tabIndex={-1}>
                      <FolderIcon /> <span className="truncate font-medium">{d.name}</span>
                    </button>
                  </td>
                  {showOwner && <td className="table-td hidden text-slate-500 lg:table-cell">—</td>}
                  {showWorkspace && <td className="table-td hidden lg:table-cell" />}
                  <td className="table-td hidden text-slate-500 sm:table-cell">{formatRelative(d.updatedAt)}</td>
                  <td className="table-td hidden text-right text-slate-500 sm:table-cell">—</td>
                  <td className="table-td"><Menu items={folderMenu(d)} /></td>
                </tr>
              ))}
              {files.map((f) => (
                <tr key={f.id} tabIndex={0} className="hover:bg-slate-50 focus:bg-teal-50 focus:outline-none"
                  onDoubleClick={() => openFile(f)} onKeyDown={(e) => onKey(e, () => openFile(f))}>
                  <td className="table-td">
                    <div className="flex min-w-0 items-center gap-3">
                      <FileIcon mime={f.mimeType} name={f.name} />
                      <span className="truncate" title={f.name}>{f.name}</span>
                      <ScanBadge status={f.scanStatus} />
                      {f.shared && <Users2 className="h-3.5 w-3.5 shrink-0 text-slate-400" aria-label="Shared" />}
                      {f.starred && <Star className="h-3.5 w-3.5 shrink-0 fill-amber-400 text-amber-400" aria-label="Starred" />}
                    </div>
                  </td>
                  {showOwner && <td className="table-td hidden truncate text-slate-500 lg:table-cell">{f.ownerName}</td>}
                  {showWorkspace && <td className="table-td hidden truncate text-slate-500 lg:table-cell">{f.workspaceName ?? 'This workspace'}</td>}
                  <td className="table-td hidden text-slate-500 sm:table-cell">{formatRelative(f.updatedAt)}</td>
                  <td className="table-td hidden text-right text-slate-500 sm:table-cell">{formatBytes(f.sizeBytes)}</td>
                  <td className="table-td"><Menu items={fileMenu(f)} /></td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}

      <PromptDialog
        open={dialog?.kind === 'rename-file'}
        title="Rename file"
        label="Name"
        initial={dialog?.kind === 'rename-file' ? dialog.file.name : ''}
        busy={mutate.isPending}
        onClose={() => setDialog(null)}
        onSubmit={(name) => {
          if (dialog?.kind !== 'rename-file') return;
          const f = dialog.file;
          mutate.mutate(() => api(`/files/${f.id}`, { method: 'PATCH', body: { name, version: f.version } }), { onSuccess: () => setDialog(null) });
        }}
      />
      <PromptDialog
        open={dialog?.kind === 'rename-folder'}
        title="Rename folder"
        label="Name"
        initial={dialog?.kind === 'rename-folder' ? dialog.folder.name : ''}
        busy={mutate.isPending}
        onClose={() => setDialog(null)}
        onSubmit={(name) => {
          if (dialog?.kind !== 'rename-folder') return;
          const d = dialog.folder;
          mutate.mutate(() => api(`/drive/folders/${d.id}`, { method: 'PATCH', body: { name, version: d.version } }), { onSuccess: () => setDialog(null) });
        }}
      />
      {dialog?.kind === 'share' && <ShareDialog file={dialog.file} onClose={() => { setDialog(null); refresh(); }} />}
      {(dialog?.kind === 'move-file' || dialog?.kind === 'move-folder') && (
        <MoveDialog
          itemName={dialog.kind === 'move-file' ? dialog.file.name : dialog.folder.name}
          excludeFolderId={dialog.kind === 'move-folder' ? dialog.folder.id : undefined}
          onClose={() => setDialog(null)}
          onMove={(target) => {
            const call = dialog.kind === 'move-file'
              ? () => api(`/files/${dialog.file.id}`, { method: 'PATCH', body: { move: true, folderId: target, version: dialog.file.version } })
              : () => api(`/drive/folders/${dialog.folder.id}`, { method: 'PATCH', body: { move: true, parentId: target, version: dialog.folder.version } });
            mutate.mutate(call, { onSuccess: () => { setDialog(null); toast.success('Moved'); } });
          }}
        />
      )}
      {dialog?.kind === 'versions' && <VersionsDialog file={dialog.file} onClose={() => setDialog(null)} onChanged={refresh} />}
      {dialog?.kind === 'preview' && <PreviewModal file={dialog.file} onClose={() => { setDialog(null); refresh(); }} />}
      {dialog?.kind === 'details' && <DetailsDialog file={dialog.file} onClose={() => setDialog(null)} />}
    </>
  );
}

export function ViewToggle() {
  const { view, setView } = useUi();
  return (
    <div className="inline-flex rounded-lg border border-slate-300 bg-white p-0.5" role="group" aria-label="View">
      {(['list', 'grid'] as const).map((v) => (
        <button key={v} onClick={() => setView(v)} aria-pressed={view === v}
          className={cx('rounded-md px-2.5 py-1 text-xs font-medium capitalize', view === v ? 'bg-navy-900 text-white' : 'text-slate-600')}>
          {v}
        </button>
      ))}
    </div>
  );
}
