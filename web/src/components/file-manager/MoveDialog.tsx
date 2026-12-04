import { useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import { ChevronRight, Home } from 'lucide-react';
import { Modal } from '../common/Modal';
import { FolderIcon } from '../common/FileIcon';
import { Loading } from '../common/Spinner';
import { api } from '../../services/api';
import type { FolderListing } from '../../types';

export function MoveDialog({ itemName, excludeFolderId, onClose, onMove }: {
  itemName: string; excludeFolderId?: string; onClose: () => void; onMove: (folderId: string | null) => void;
}) {
  const [folderId, setFolderId] = useState<string | null>(null);
  const { data, isLoading } = useQuery({
    queryKey: ['drive', 'picker', folderId],
    queryFn: () => api<FolderListing>(`/drive/files?size=1${folderId ? `&folderId=${folderId}` : ''}`),
  });
  return (
    <Modal open onClose={onClose} title={`Move "${itemName}"`}
      footer={<>
        <button className="btn-secondary" onClick={onClose}>Cancel</button>
        <button className="btn-primary" onClick={() => onMove(folderId)}>Move here</button>
      </>}>
      <nav className="mb-3 flex flex-wrap items-center gap-1 text-sm" aria-label="Destination">
        <button className="btn-ghost px-2 py-1" onClick={() => setFolderId(null)}><Home className="h-4 w-4" /> My Drive</button>
        {data?.breadcrumbs.map((c) => (
          <span key={c.id} className="flex items-center gap-1">
            <ChevronRight className="h-4 w-4 text-slate-400" />
            <button className="btn-ghost px-2 py-1" onClick={() => setFolderId(c.id)}>{c.name}</button>
          </span>
        ))}
      </nav>
      {isLoading ? <Loading /> : (
        <ul className="max-h-72 divide-y divide-slate-100 overflow-y-auto rounded-lg border border-slate-200">
          {data?.folders.filter((f) => f.id !== excludeFolderId).map((f) => (
            <li key={f.id}>
              <button className="flex w-full items-center gap-3 px-3 py-2 text-left text-sm hover:bg-slate-50" onClick={() => setFolderId(f.id)}>
                <FolderIcon /> {f.name}
              </button>
            </li>
          ))}
          {!data?.folders.filter((f) => f.id !== excludeFolderId).length && <li className="px-3 py-6 text-center text-sm text-slate-500">No subfolders</li>}
        </ul>
      )}
    </Modal>
  );
}
