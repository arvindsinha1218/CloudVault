import { pollWhileScanning } from '../utils/format';
import type { ReactNode } from 'react';
import { useQuery } from '@tanstack/react-query';
import { useNavigate } from 'react-router-dom';
import { api, errorMessage } from '../services/api';
import type { FileItem } from '../types';
import { FileBrowser, ViewToggle } from '../components/file-manager/FileBrowser';
import { Loading } from '../components/common/Spinner';
import { EmptyState } from '../components/common/EmptyState';

export function SimpleListPage({ title, path, empty, icon, showWorkspace }: {
  title: string; path: string; empty: string; icon: ReactNode; showWorkspace?: boolean;
}) {
  const navigate = useNavigate();
  const { data, isLoading, error } = useQuery({ queryKey: ['drive', path], queryFn: () => api<FileItem[]>(path), refetchInterval: (q) => pollWhileScanning(q.state.data) });
  return (
    <div className="p-4 lg:p-6">
      <div className="mb-5 flex items-center justify-between">
        <h1 className="page-title">{title}</h1>
        <ViewToggle />
      </div>
      {isLoading ? <Loading /> : error ? <p className="text-sm text-red-600">{errorMessage(error)}</p> : (
        <FileBrowser files={data ?? []} showWorkspace={showWorkspace} onOpenFolder={(id) => navigate(`/drive/folder/${id}`)}
          emptyState={<EmptyState icon={icon} title={empty} />} />
      )}
    </div>
  );
}
