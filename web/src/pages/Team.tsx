import { useState } from 'react';
import { Link } from 'react-router-dom';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Building2, Trash2, UserPlus } from 'lucide-react';
import { z } from 'zod';
import { api, ApiError, errorMessage } from '../services/api';
import type { Invitation, Member, Page, Role } from '../types';
import { Loading } from '../components/common/Spinner';
import { ConfirmDialog } from '../components/common/ConfirmDialog';
import { useAuth, isTenantAdmin } from '../store/auth';
import { toast } from '../store/ui';
import { formatDate, cx } from '../utils/format';

interface AuditRow { id: string; action: string; detail: string | null; actor: string; ipAddress: string | null; createdAt: string }

export default function Team() {
  const tenant = useAuth((s) => s.tenant);
  const user = useAuth((s) => s.user);
  const admin = isTenantAdmin(tenant);
  const qc = useQueryClient();
  const [tab, setTab] = useState<'members' | 'audit'>('members');
  const [email, setEmail] = useState('');
  const [role, setRole] = useState<Role>('MEMBER');
  const [removing, setRemoving] = useState<Member | null>(null);
  const members = useQuery({ queryKey: ['members'], queryFn: () => api<Member[]>('/tenants/current/members') });
  const invites = useQuery({ queryKey: ['invites'], queryFn: () => api<Invitation[]>('/tenants/current/invitations'), enabled: admin });
  const refresh = () => {
    void qc.invalidateQueries({ queryKey: ['members'] });
    void qc.invalidateQueries({ queryKey: ['invites'] });
  };
  const invite = useMutation({
    mutationFn: () => api(`/tenants/${tenant!.id}/members`, { method: 'POST', body: { email: z.string().email('Enter a valid email').parse(email.trim()), role } }),
    onSuccess: () => { setEmail(''); toast.success('Invitation sent'); refresh(); },
    onError: (e) => toast.error(e instanceof z.ZodError ? e.issues[0].message : errorMessage(e)),
  });
  const act = useMutation({ mutationFn: (fn: () => Promise<unknown>) => fn(), onSuccess: refresh, onError: (e) => toast.error(errorMessage(e)) });

  if (!tenant) return null;
  return (
    <div className="mx-auto max-w-5xl space-y-6 p-4 lg:p-6">
      <div>
        <h1 className="page-title">Team</h1>
        <p className="mt-1 text-sm text-slate-500">{tenant.name} · {tenant.type === 'BUSINESS' ? 'Business workspace' : 'Personal workspace'} · {tenant.planName}</p>
      </div>
      {tenant.type === 'PERSONAL' && (
        <div className="card flex flex-wrap items-center gap-4 p-5">
          <Building2 className="h-8 w-8 text-teal-600" />
          <div className="flex-1 text-sm">
            <p className="font-medium text-navy-900">Working with a team?</p>
            <p className="text-slate-500">Create a business workspace for shared folders, roles, audit history and team storage. Family plans can also invite up to 5 people here.</p>
          </div>
          <p className="text-xs text-slate-500">Use the workspace switcher (top right) → Create business workspace</p>
        </div>
      )}
      <div className="flex gap-1 border-b border-slate-200" role="tablist">
        {(['members', 'audit'] as const).map((t) => (
          <button key={t} role="tab" aria-selected={tab === t} onClick={() => setTab(t)}
            className={cx('-mb-px border-b-2 px-4 py-2 text-sm font-medium capitalize', tab === t ? 'border-teal-600 text-teal-700' : 'border-transparent text-slate-500 hover:text-slate-800')}>
            {t === 'audit' ? 'Audit log' : 'Members'}
          </button>
        ))}
      </div>

      {tab === 'members' ? (
        <>
          {admin && (
            <form className="card flex flex-col gap-2 p-4 sm:flex-row" onSubmit={(e) => { e.preventDefault(); invite.mutate(); }}>
              <input className="input flex-1" type="email" placeholder="colleague@company.com" value={email} onChange={(e) => setEmail(e.target.value)} aria-label="Email to invite" />
              <select className="input sm:w-36" value={role} onChange={(e) => setRole(e.target.value as Role)} aria-label="Role">
                <option value="ADMIN">Admin</option>
                <option value="MEMBER">Member</option>
                <option value="VIEWER">Viewer</option>
              </select>
              <button className="btn-primary" disabled={invite.isPending}><UserPlus className="h-4 w-4" /> Invite</button>
            </form>
          )}
          <div className="card overflow-x-auto">
            {members.isLoading ? <Loading /> : (
              <table className="w-full min-w-[560px]">
                <thead className="border-b border-slate-200"><tr><th className="table-th">Member</th><th className="table-th">Role</th><th className="table-th">Joined</th><th className="table-th" /></tr></thead>
                <tbody className="divide-y divide-slate-100">
                  {members.data?.map((m) => (
                    <tr key={m.userId}>
                      <td className="table-td"><p className="font-medium">{m.fullName ?? m.email}{m.userId === user?.id && <span className="text-slate-400"> (you)</span>}</p><p className="text-xs text-slate-500">{m.email}</p></td>
                      <td className="table-td">
                        {admin && m.role !== 'OWNER' && m.userId !== user?.id ? (
                          <select className="input w-32 py-1" value={m.role} aria-label={`Role for ${m.email}`}
                            onChange={(e) => act.mutate(() => api(`/tenants/current/members/${m.userId}`, { method: 'PATCH', body: { role: e.target.value } }))}>
                            <option value="ADMIN">Admin</option><option value="MEMBER">Member</option><option value="VIEWER">Viewer</option>
                          </select>
                        ) : <span className="capitalize text-slate-700">{m.role.toLowerCase()}</span>}
                      </td>
                      <td className="table-td text-slate-500">{formatDate(m.joinedAt)}</td>
                      <td className="table-td text-right">
                        {m.role !== 'OWNER' && (admin || m.userId === user?.id) && (
                          <button className="btn-ghost py-1 text-red-600" onClick={() => setRemoving(m)}>
                            <Trash2 className="h-4 w-4" /> {m.userId === user?.id ? 'Leave' : 'Remove'}
                          </button>
                        )}
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            )}
          </div>
          {admin && !!invites.data?.length && (
            <div className="card">
              <h2 className="border-b border-slate-200 px-4 py-3 text-sm font-semibold text-navy-900">Pending invitations</h2>
              <ul className="divide-y divide-slate-100">
                {invites.data.map((i) => (
                  <li key={i.id} className="flex items-center gap-3 px-4 py-2.5 text-sm">
                    <span className="flex-1">{i.email} <span className="text-slate-500">· {i.role.toLowerCase()} · expires {formatDate(i.expiresAt)}</span></span>
                    <button className="btn-ghost py-1 text-red-600" onClick={() => act.mutate(() => api(`/tenants/current/invitations/${i.id}`, { method: 'DELETE' }))}>Revoke</button>
                  </li>
                ))}
              </ul>
            </div>
          )}
          <p className="text-xs text-slate-500">
            Roles: <b>Owner/Admin</b> manage members, billing and all files · <b>Member</b> uploads, organises and shares · <b>Viewer</b> can view and download only.
          </p>
        </>
      ) : <AuditLog admin={admin} />}

      <ConfirmDialog open={!!removing} danger title={removing?.userId === user?.id ? 'Leave workspace?' : 'Remove member?'}
        confirmLabel={removing?.userId === user?.id ? 'Leave' : 'Remove'}
        message={removing?.userId === user?.id ? 'You will lose access to this workspace\'s files.' : `${removing?.email} will lose access to this workspace. Files they uploaded stay in the workspace.`}
        onClose={() => setRemoving(null)}
        onConfirm={() => removing && act.mutate(() => api(`/tenants/current/members/${removing.userId}`, { method: 'DELETE' }), {
          onSuccess: () => { setRemoving(null); if (removing.userId === user?.id) window.location.assign('/drive'); },
        })} />
    </div>
  );
}

function AuditLog({ admin }: { admin: boolean }) {
  const [page, setPage] = useState(0);
  const [action, setAction] = useState('');
  const q = useQuery({
    queryKey: ['audit', page, action],
    queryFn: () => api<Page<AuditRow>>(`/audit?page=${page}&size=50${action ? `&action=${action}` : ''}`),
    enabled: admin,
    retry: false,
  });
  if (!admin) return <p className="text-sm text-slate-500">Only owners and admins can view the audit log.</p>;
  if (q.error instanceof ApiError && q.error.code === 'PLAN_FEATURE_UNAVAILABLE') {
    return <div className="card p-6 text-sm"><p className="font-medium text-navy-900">Audit logs are available on paid plans.</p><Link to="/billing" className="btn-primary mt-3">See plans</Link></div>;
  }
  return (
    <div className="space-y-3">
      <select className="input w-56" value={action} onChange={(e) => { setAction(e.target.value); setPage(0); }} aria-label="Filter by action">
        <option value="">All activity</option>
        <option value="FILE">Files</option>
        <option value="FOLDER">Folders</option>
        <option value="SHARE">Share links</option>
        <option value="PERMISSION">Permissions</option>
        <option value="MEMBER">Members</option>
        <option value="LOGIN">Sign-ins</option>
        <option value="SUBSCRIPTION">Billing</option>
      </select>
      <div className="card overflow-x-auto">
        {q.isLoading ? <Loading /> : (
          <table className="w-full min-w-[720px]">
            <thead className="border-b border-slate-200"><tr><th className="table-th">When</th><th className="table-th">Who</th><th className="table-th">Action</th><th className="table-th">Detail</th><th className="table-th">IP</th></tr></thead>
            <tbody className="divide-y divide-slate-100">
              {q.data?.items.map((a) => (
                <tr key={a.id}>
                  <td className="table-td whitespace-nowrap text-slate-500">{formatDate(a.createdAt, true)}</td>
                  <td className="table-td">{a.actor}</td>
                  <td className="table-td"><code className="rounded bg-slate-100 px-1.5 py-0.5 text-xs">{a.action}</code></td>
                  <td className="table-td max-w-xs truncate text-slate-600" title={a.detail ?? ''}>{a.detail}</td>
                  <td className="table-td text-slate-400">{a.ipAddress}</td>
                </tr>
              ))}
            </tbody>
          </table>
        )}
      </div>
      {q.data && q.data.total > 50 && (
        <div className="flex justify-end gap-2">
          <button className="btn-secondary py-1" disabled={page === 0} onClick={() => setPage((p) => p - 1)}>Previous</button>
          <button className="btn-secondary py-1" disabled={(page + 1) * 50 >= q.data.total} onClick={() => setPage((p) => p + 1)}>Next</button>
        </div>
      )}
    </div>
  );
}
