import { pollWhileScanning } from '../utils/format';
import { useQuery } from '@tanstack/react-query';
import { useNavigate, useSearchParams } from 'react-router-dom';
import { Search as SearchIcon } from 'lucide-react';
import { api } from '../services/api';
import type { FileItem, FolderItem } from '../types';
import { FileBrowser, ViewToggle } from '../components/file-manager/FileBrowser';
import { Loading } from '../components/common/Spinner';
import { EmptyState } from '../components/common/EmptyState';

export default function Search() {
  const [params] = useSearchParams();
  const q = params.get('q') ?? '';
  const navigate = useNavigate();
  const { data, isLoading } = useQuery({
    queryKey: ['drive', 'search', q],
    queryFn: () => api<{ folders: FolderItem[]; files: FileItem[] }>(`/drive/search?q=${encodeURIComponent(q)}`),
    enabled: !!q,
    refetchInterval: (query) => pollWhileScanning(query.state.data?.files),
  });
  return (
    <div className="p-4 lg:p-6">
      <div className="mb-5 flex items-center justify-between">
        <h1 className="page-title">Results for "{q}"</h1>
        <ViewToggle />
      </div>
      {isLoading ? <Loading label="Searching…" /> : (
        <FileBrowser folders={data?.folders ?? []} files={data?.files ?? []} onOpenFolder={(id) => navigate(`/drive/folder/${id}`)}
          emptyState={<EmptyState icon={<SearchIcon className="h-7 w-7" />} title="No matches" description="Try a different name or part of a name." />} />
      )}
    </div>
  );
}
