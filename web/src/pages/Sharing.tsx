import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Link2, Lock } from 'lucide-react';
import { api, errorMessage } from '../services/api';
import type { ShareLink } from '../types';
import { Loading } from '../components/common/Spinner';
import { EmptyState } from '../components/common/EmptyState';
import { StatusBadge } from '../components/common/Badges';
import { useAuth, isTenantAdmin } from '../store/auth';
import { toast } from '../store/ui';
import { formatDate } from '../utils/format';

export default function Sharing() {
  const qc = useQueryClient();
  const admin = isTenantAdmin(useAuth((s) => s.tenant));
  const { data, isLoading } = useQuery({ queryKey: ['links', 'all'], queryFn: () => api<ShareLink[]>('/shares') });
  const revoke = useMutation({
    mutationFn: (id: string) => api(`/shares/${id}`, { method: 'DELETE' }),
    onSuccess: () => {
      toast.success('Link revoked');
      void qc.invalidateQueries({ queryKey: ['links'] });
    },
    onError: (e) => toast.error(errorMessage(e)),
  });
  return (
    <div className="p-4 lg:p-6">
      <h1 className="page-title">Sharing</h1>
      <p className="mb-5 mt-1 text-sm text-slate-500">{admin ? 'All share links in this workspace.' : 'Share links you created.'} Links are shown once at creation; here you can track and revoke them.</p>
      {isLoading ? <Loading /> : !data?.length ? (
        <EmptyState icon={<Link2 className="h-7 w-7" />} title="No share links yet" description="Use Share on any file to create an expiring link." />
      ) : (
        <div className="card overflow-x-auto">
          <table className="w-full min-w-[720px]">
            <thead className="border-b border-slate-200">
              <tr>
                <th className="table-th">File</th><th className="table-th">Status</th><th className="table-th">Expires</th>
                <th className="table-th">Downloads</th>{admin && <th className="table-th">Created by</th>}<th className="table-th" />
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-100">
              {data.map((l) => (
                <tr key={l.id}>
                  <td className="table-td font-medium">
                    <span className="flex items-center gap-2">{l.fileName}{l.passwordProtected && <Lock className="h-3.5 w-3.5 text-slate-400" aria-label="Password protected" />}</span>
                  </td>
                  <td className="table-td"><StatusBadge status={l.status} /></td>
                  <td className="table-td text-slate-500">{formatDate(l.expiresAt)}</td>
                  <td className="table-td text-slate-500">{l.downloadCount}{l.maxDownloads ? ` / ${l.maxDownloads}` : ''}</td>
                  {admin && <td className="table-td text-slate-500">{l.createdBy}</td>}
                  <td className="table-td text-right">
                    {l.status === 'ACTIVE' && <button className="btn-ghost py-1 text-red-600" onClick={() => revoke.mutate(l.id)}>Revoke</button>}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </div>
  );
}
