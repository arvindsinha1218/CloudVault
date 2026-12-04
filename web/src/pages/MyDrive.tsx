import { useRef, useState } from 'react';
import { Link, useNavigate, useParams } from 'react-router-dom';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { ChevronRight, FolderPlus, HardDrive, Upload, Plus } from 'lucide-react';
import { api, errorMessage } from '../services/api';
import type { FolderListing } from '../types';
import { FileBrowser, ViewToggle } from '../components/file-manager/FileBrowser';
import { Loading } from '../components/common/Spinner';
import { EmptyState } from '../components/common/EmptyState';
import { PromptDialog } from '../components/common/PromptDialog';
import { useUsage } from '../components/common/UsageMeter';
import { useUploads } from '../store/uploads';
import { useAuth, canWrite } from '../store/auth';
import { toast } from '../store/ui';
import { formatBytes, cx, pollWhileScanning } from '../utils/format';

export default function MyDrive() {
  const { folderId } = useParams();
  const navigate = useNavigate();
  const qc = useQueryClient();
  const tenant = useAuth((s) => s.tenant);
  const writable = canWrite(tenant);
  const enqueue = useUploads((s) => s.enqueue);
  const { data: usage } = useUsage();
  const [sort, setSort] = useState('name');
  const [dir, setDir] = useState<'asc' | 'desc'>('asc');
  const [page, setPage] = useState(0);
  const [newFolder, setNewFolder] = useState(false);
  const [menu, setMenu] = useState(false);
  const [dragging, setDragging] = useState(false);
  const fileInput = useRef<HTMLInputElement>(null);
  const PAGE = 100;

  const { data, isLoading, error } = useQuery({
    queryKey: ['drive', 'folder', folderId ?? 'root', sort, dir, page],
    queryFn: () => api<FolderListing>(`/drive/files?sort=${sort}&dir=${dir}&page=${page}&size=${PAGE}${folderId ? `&folderId=${folderId}` : ''}`),
    refetchInterval: (q) => pollWhileScanning(q.state.data?.files),
  });

  const createFolder = useMutation({
    mutationFn: (name: string) => api('/drive/folders', { method: 'POST', body: { name, parentId: folderId ?? null } }),
    onSuccess: () => {
      setNewFolder(false);
      void qc.invalidateQueries({ queryKey: ['drive'] });
    },
    onError: (e) => toast.error(errorMessage(e)),
  });

  const upload = (files: FileList | null) => {
    if (!files?.length) return;
    if (usage?.uploadsRestricted) return toast.error('Uploads are paused until your subscription is renewed.');
    const total = Array.from(files).reduce((s, f) => s + f.size, 0);
    if (usage && total > usage.availableBytes) {
      toast.error(`Not enough storage: ${formatBytes(total)} selected, ${formatBytes(usage.availableBytes)} available.`);
      return;
    }
    enqueue(files, folderId ?? null);
  };

  return (
    <div
      className="relative min-h-full p-4 lg:p-6"
      onDragOver={(e) => { if (writable && e.dataTransfer.types.includes('Files')) { e.preventDefault(); setDragging(true); } }}
      onDragLeave={(e) => { if (e.currentTarget === e.target) setDragging(false); }}
      onDrop={(e) => { e.preventDefault(); setDragging(false); if (writable) upload(e.dataTransfer.files); }}
    >
      <div className="mb-5 flex flex-wrap items-center gap-3">
        <nav className="flex min-w-0 basis-full items-center gap-1 text-lg sm:basis-auto sm:flex-1" aria-label="Breadcrumb">
          <Link to="/drive" className={cx('shrink-0 rounded-lg px-2 py-1 font-semibold hover:bg-slate-100', !folderId ? 'text-navy-900' : 'text-slate-500')}>My Drive</Link>
          {data?.breadcrumbs.map((c, i) => (
            <span key={c.id} className="flex min-w-0 items-center gap-1">
              <ChevronRight className="h-4 w-4 shrink-0 text-slate-400" />
              <Link to={`/drive/folder/${c.id}`} className={cx('truncate rounded-lg px-2 py-1 font-semibold hover:bg-slate-100', i === data.breadcrumbs.length - 1 ? 'text-navy-900' : 'text-slate-500')}>{c.name}</Link>
            </span>
          ))}
        </nav>
        <div className="flex items-center gap-2">
          <select className="input w-auto py-1.5" value={`${sort}:${dir}`} aria-label="Sort"
            onChange={(e) => { const [s, d] = e.target.value.split(':'); setSort(s); setDir(d as 'asc' | 'desc'); setPage(0); }}>
            <option value="name:asc">Name A–Z</option>
            <option value="name:desc">Name Z–A</option>
            <option value="updated:desc">Last modified</option>
            <option value="size:desc">Largest first</option>
            <option value="created:desc">Newest first</option>
          </select>
          <ViewToggle />
          {writable && (
            <div className="relative">
              <button className="btn-primary" onClick={() => setMenu((m) => !m)} aria-haspopup="menu" aria-expanded={menu}>
                <Plus className="h-4 w-4" /> New
              </button>
              {menu && (
                <div className="absolute right-0 z-30 mt-1 w-48 rounded-xl border border-slate-200 bg-white py-1 shadow-lg" role="menu" onMouseLeave={() => setMenu(false)}>
                  <button role="menuitem" className="flex w-full items-center gap-2 px-3.5 py-2 text-sm hover:bg-slate-50" onClick={() => { setMenu(false); setNewFolder(true); }}>
                    <FolderPlus className="h-4 w-4" /> New folder
                  </button>
                  <button role="menuitem" className="flex w-full items-center gap-2 px-3.5 py-2 text-sm hover:bg-slate-50" onClick={() => { setMenu(false); fileInput.current?.click(); }}>
                    <Upload className="h-4 w-4" /> Upload files
                  </button>
                </div>
              )}
            </div>
          )}
          <input ref={fileInput} type="file" multiple hidden onChange={(e) => { upload(e.target.files); e.target.value = ''; }} />
        </div>
      </div>

      {usage?.uploadsRestricted && (
        <div className="mb-4 rounded-lg border border-red-200 bg-red-50 px-4 py-2.5 text-sm text-red-800">
          Uploads are paused because your subscription payment is overdue. <Link to="/billing" className="font-medium underline">Renew now</Link>. You can still download and delete files.
        </div>
      )}
      {!writable && <p className="mb-4 rounded-lg bg-slate-100 px-4 py-2 text-sm text-slate-600">You have view-only access to this workspace.</p>}

      {isLoading ? <Loading /> : error ? (
        <EmptyState icon={<HardDrive className="h-7 w-7" />} title="Folder not available" description={errorMessage(error)}
          action={<button className="btn-secondary" onClick={() => navigate('/drive')}>Go to My Drive</button>} />
      ) : data && (
        <>
          <FileBrowser
            folders={data.folders}
            files={data.files}
            onOpenFolder={(id) => navigate(`/drive/folder/${id}`)}
            emptyState={
              <EmptyState icon={<Upload className="h-7 w-7" />} title={folderId ? 'This folder is empty' : 'Your drive is empty'}
                description={writable ? 'Drag files here or use the New button to upload files and create folders.' : 'Nothing has been added yet.'}
                action={writable && <button className="btn-primary" onClick={() => fileInput.current?.click()}><Upload className="h-4 w-4" /> Upload files</button>} />
            }
          />
          {data.totalFiles > PAGE && (
            <div className="mt-4 flex items-center justify-end gap-2 text-sm text-slate-600">
              <span>{page * PAGE + 1}–{Math.min((page + 1) * PAGE, data.totalFiles)} of {data.totalFiles} files</span>
              <button className="btn-secondary py-1" disabled={page === 0} onClick={() => setPage((p) => p - 1)}>Previous</button>
              <button className="btn-secondary py-1" disabled={(page + 1) * PAGE >= data.totalFiles} onClick={() => setPage((p) => p + 1)}>Next</button>
            </div>
          )}
        </>
      )}

      {dragging && (
        <div className="pointer-events-none absolute inset-2 z-20 flex items-center justify-center rounded-2xl border-2 border-dashed border-teal-500 bg-teal-50/80">
          <p className="text-lg font-semibold text-teal-800">Drop files to upload{data?.folder ? ` to "${data.folder.name}"` : ''}</p>
        </div>
      )}
      <PromptDialog open={newFolder} title="New folder" label="Folder name" initial="Untitled folder" confirmLabel="Create"
        busy={createFolder.isPending} onSubmit={(n) => createFolder.mutate(n)} onClose={() => setNewFolder(false)} />
    </div>
  );
}
