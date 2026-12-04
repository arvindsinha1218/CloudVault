import { useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { AlertOctagon, AlertTriangle, Info, RefreshCw } from 'lucide-react';
import { api, errorMessage } from '../services/api';
import type { Page, Payment, Plan } from '../types';
import { Loading } from '../components/common/Spinner';
import { StatusBadge } from '../components/common/Badges';
import { toast } from '../store/ui';
import { formatBytes, formatDate, formatInr, cx } from '../utils/format';

type Tab = 'overview' | 'customers' | 'plans' | 'payments' | 'support';

export default function Admin() {
  const [tab, setTab] = useState<Tab>('overview');
  return (
    <div className="mx-auto max-w-7xl p-4 lg:p-6">
      <h1 className="page-title">Platform admin</h1>
      <p className="mb-5 mt-1 text-sm text-slate-500">Operations console. Admins see metadata only and never file contents.</p>
      <div className="mb-6 flex gap-1 overflow-x-auto border-b border-slate-200" role="tablist">
        {(['overview', 'customers', 'plans', 'payments', 'support'] as Tab[]).map((t) => (
          <button key={t} role="tab" aria-selected={tab === t} onClick={() => setTab(t)}
            className={cx('-mb-px border-b-2 px-4 py-2 text-sm font-medium capitalize', tab === t ? 'border-teal-600 text-teal-700' : 'border-transparent text-slate-500 hover:text-slate-800')}>{t}</button>
        ))}
      </div>
      {tab === 'overview' && <Overview />}
      {tab === 'customers' && <Customers />}
      {tab === 'plans' && <Plans />}
      {tab === 'payments' && <Payments />}
      {tab === 'support' && <SupportQueue />}
    </div>
  );
}

interface Analytics {
  tenants: number; businessTenants: number; users: number; files: number; storageUsedBytes: number; storageReservedBytes: number;
  paidSubscriptions: number; mrrPaise: number; revenue30dPaise: number; uploads24h: number; failedUploads24h: number; scanBacklog: number; quarantined: number;
  planDistribution: { code: string; name: string; tenants: number }[];
  signupsByDay: { day: string; count: number }[];
  lastReconciliation: { startedAt: string; tenantsChecked: number; mismatches: number } | null;
}
interface Alert { severity: 'critical' | 'warning' | 'info'; title: string; detail: string; at: string | null }

function Stat({ label, value, sub }: { label: string; value: string; sub?: string }) {
  return <div className="card p-4"><p className="text-xs font-medium uppercase tracking-wide text-slate-500">{label}</p><p className="mt-1 text-2xl font-bold text-navy-900">{value}</p>{sub && <p className="text-xs text-slate-500">{sub}</p>}</div>;
}

function Overview() {
  const qc = useQueryClient();
  const a = useQuery({ queryKey: ['admin', 'analytics'], queryFn: () => api<Analytics>('/admin/analytics'), refetchInterval: 30_000 });
  const alerts = useQuery({ queryKey: ['admin', 'alerts'], queryFn: () => api<Alert[]>('/admin/alerts'), refetchInterval: 30_000 });
  const reconcile = useMutation({
    mutationFn: () => api<{ tenantsChecked: number; mismatches: number }>('/admin/reconcile', { method: 'POST' }),
    onSuccess: (r) => { toast.success(`Checked ${r.tenantsChecked} tenants, corrected ${r.mismatches}`); void qc.invalidateQueries({ queryKey: ['admin'] }); },
    onError: (e) => toast.error(errorMessage(e)),
  });
  if (!a.data) return <Loading />;
  const d = a.data;
  const maxPlan = Math.max(1, ...d.planDistribution.map((p) => p.tenants));
  const maxSignup = Math.max(1, ...d.signupsByDay.map((s) => s.count));
  return (
    <div className="space-y-6">
      <div className="grid grid-cols-2 gap-4 lg:grid-cols-4">
        <Stat label="MRR" value={formatInr(d.mrrPaise)} sub={`${d.paidSubscriptions} paid subscriptions`} />
        <Stat label="Revenue (30 days)" value={formatInr(d.revenue30dPaise)} />
        <Stat label="Customers" value={d.tenants.toLocaleString('en-IN')} sub={`${d.businessTenants} business · ${d.users} users`} />
        <Stat label="Storage" value={formatBytes(d.storageUsedBytes)} sub={`${formatBytes(d.storageReservedBytes)} reserved · ${d.files.toLocaleString('en-IN')} files`} />
        <Stat label="Uploads (24h)" value={String(d.uploads24h)} sub={`${d.failedUploads24h} failed or expired`} />
        <Stat label="Scan backlog" value={String(d.scanBacklog)} sub={`${d.quarantined} quarantined total`} />
        <div className="card col-span-2 flex items-center justify-between gap-4 p-4">
          <div><p className="text-xs font-medium uppercase tracking-wide text-slate-500">Usage reconciliation</p>
            <p className="mt-1 text-sm text-slate-700">{d.lastReconciliation ? `${formatDate(d.lastReconciliation.startedAt, true)} · ${d.lastReconciliation.tenantsChecked} checked · ${d.lastReconciliation.mismatches} corrected` : 'Not run yet'}</p></div>
          <button className="btn-secondary" onClick={() => reconcile.mutate()} disabled={reconcile.isPending}><RefreshCw className="h-4 w-4" /> Run now</button>
        </div>
      </div>

      <div className="grid gap-6 lg:grid-cols-2">
        <div className="card p-5">
          <h2 className="mb-4 font-semibold text-navy-900">Customers by plan</h2>
          <ul className="space-y-2.5">
            {d.planDistribution.map((p) => (
              <li key={p.code} className="text-sm">
                <div className="mb-1 flex justify-between"><span>{p.name}</span><span className="text-slate-500">{p.tenants}</span></div>
                <div className="h-2 rounded-full bg-slate-100"><div className="h-full rounded-full bg-teal-500" style={{ width: `${(p.tenants / maxPlan) * 100}%` }} /></div>
              </li>
            ))}
          </ul>
        </div>
        <div className="card p-5">
          <h2 className="mb-4 font-semibold text-navy-900">Sign-ups (30 days)</h2>
          {!d.signupsByDay.length ? <p className="text-sm text-slate-500">No sign-ups yet.</p> : (
            <div className="flex h-40 items-end gap-1">
              {d.signupsByDay.map((s) => (
                <div key={s.day} className="group relative flex-1 rounded-t bg-indigo-400 hover:bg-indigo-500" style={{ height: `${(s.count / maxSignup) * 100}%` }} title={`${s.day}: ${s.count}`} />
              ))}
            </div>
          )}
        </div>
      </div>

      <div className="card">
        <h2 className="border-b border-slate-200 px-5 py-3 font-semibold text-navy-900">Alerts</h2>
        <ul className="divide-y divide-slate-100">
          {alerts.data?.map((al, i) => {
            const Icon = al.severity === 'critical' ? AlertOctagon : al.severity === 'warning' ? AlertTriangle : Info;
            return (
              <li key={i} className="flex items-start gap-3 px-5 py-3 text-sm">
                <Icon className={cx('mt-0.5 h-4 w-4 shrink-0', al.severity === 'critical' ? 'text-red-600' : al.severity === 'warning' ? 'text-amber-600' : 'text-sky-600')} />
                <div className="flex-1"><p className="font-medium text-slate-800">{al.title}</p><p className="text-slate-500">{al.detail}</p></div>
                {al.at && <span className="text-xs text-slate-400">{formatDate(al.at, true)}</span>}
              </li>
            );
          })}
          {alerts.data && !alerts.data.length && <li className="px-5 py-6 text-center text-sm text-slate-500">All clear</li>}
        </ul>
      </div>
    </div>
  );
}

interface Customer { id: string; name: string; type: string; status: string; createdAt: string; ownerEmail: string | null; usedBytes: number; fileCount: number; planName: string | null; subscriptionStatus: string | null; members: number }

function Customers() {
  const qc = useQueryClient();
  const [q, setQ] = useState('');
  const [page, setPage] = useState(0);
  const { data } = useQuery({ queryKey: ['admin', 'customers', q, page], queryFn: () => api<Page<Customer>>(`/admin/customers?q=${encodeURIComponent(q)}&page=${page}`) });
  const setStatus = useMutation({
    mutationFn: ({ id, status }: { id: string; status: string }) => api(`/admin/customers/${id}`, { method: 'PATCH', body: { status } }),
    onSuccess: () => void qc.invalidateQueries({ queryKey: ['admin', 'customers'] }),
    onError: (e) => toast.error(errorMessage(e)),
  });
  return (
    <div className="space-y-3">
      <input className="input max-w-sm" placeholder="Search by workspace or owner email" value={q} onChange={(e) => { setQ(e.target.value); setPage(0); }} aria-label="Search customers" />
      <div className="card overflow-x-auto">
        <table className="w-full min-w-[900px]">
          <thead className="border-b border-slate-200"><tr><th className="table-th">Workspace</th><th className="table-th">Owner</th><th className="table-th">Plan</th><th className="table-th">Storage</th><th className="table-th">Members</th><th className="table-th">Created</th><th className="table-th">Status</th><th className="table-th" /></tr></thead>
          <tbody className="divide-y divide-slate-100">
            {data?.items.map((c) => (
              <tr key={c.id}>
                <td className="table-td font-medium">{c.name}<p className="text-xs font-normal text-slate-400">{c.type.toLowerCase()}</p></td>
                <td className="table-td text-slate-600">{c.ownerEmail}</td>
                <td className="table-td">{c.planName ?? '—'}{c.subscriptionStatus && c.subscriptionStatus !== 'ACTIVE' && <> <StatusBadge status={c.subscriptionStatus} /></>}</td>
                <td className="table-td text-slate-600">{formatBytes(c.usedBytes)} <span className="text-slate-400">· {c.fileCount} files</span></td>
                <td className="table-td text-slate-600">{c.members}</td>
                <td className="table-td text-slate-500">{formatDate(c.createdAt)}</td>
                <td className="table-td"><StatusBadge status={c.status} /></td>
                <td className="table-td text-right">
                  {c.status === 'ACTIVE'
                    ? <button className="btn-ghost py-1 text-red-600" onClick={() => setStatus.mutate({ id: c.id, status: 'SUSPENDED' })}>Suspend</button>
                    : <button className="btn-ghost py-1" onClick={() => setStatus.mutate({ id: c.id, status: 'ACTIVE' })}>Reactivate</button>}
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
      {data && data.total > data.size && (
        <div className="flex items-center justify-end gap-2 text-sm text-slate-500">
          {page * data.size + 1}–{Math.min(data.total, (page + 1) * data.size)} of {data.total}
          <button className="btn-secondary py-1" disabled={page === 0} onClick={() => setPage(page - 1)}>Previous</button>
          <button className="btn-secondary py-1" disabled={(page + 1) * data.size >= data.total} onClick={() => setPage(page + 1)}>Next</button>
        </div>
      )}
    </div>
  );
}

const GB = 1024 ** 3;

function Plans() {
  const qc = useQueryClient();
  const { data } = useQuery({ queryKey: ['admin', 'plans'], queryFn: () => api<(Plan & { active: boolean })[]>('/admin/plans') });
  const [edit, setEdit] = useState<Record<string, { price: string; gb: string; users: string }>>({});
  const save = useMutation({
    mutationFn: ({ code, body }: { code: string; body: Record<string, unknown> }) => api(`/admin/plans/${code}`, { method: 'PATCH', body }),
    onSuccess: (_d, v) => {
      toast.success('Plan updated');
      setEdit((e) => { const n = { ...e }; delete n[v.code]; return n; });
      void qc.invalidateQueries({ queryKey: ['admin', 'plans'] });
      void qc.invalidateQueries({ queryKey: ['plans'] });
    },
    onError: (e) => toast.error(errorMessage(e)),
  });
  if (!data) return <Loading />;
  return (
    <div className="card overflow-x-auto">
      <table className="w-full min-w-[820px]">
        <thead className="border-b border-slate-200"><tr><th className="table-th">Plan</th><th className="table-th">Price (₹/month)</th><th className="table-th">Storage (GB)</th><th className="table-th">Users</th><th className="table-th">Active</th><th className="table-th" /></tr></thead>
        <tbody className="divide-y divide-slate-100">
          {data.map((p) => {
            const e = edit[p.code];
            return (
              <tr key={p.code}>
                <td className="table-td font-medium">{p.name}<p className="font-mono text-xs font-normal text-slate-400">{p.code}</p></td>
                {e ? (
                  <>
                    <td className="table-td"><input className="input w-28 py-1" type="number" min={0} value={e.price} onChange={(x) => setEdit({ ...edit, [p.code]: { ...e, price: x.target.value } })} aria-label="Price" /></td>
                    <td className="table-td"><input className="input w-24 py-1" type="number" min={1} value={e.gb} onChange={(x) => setEdit({ ...edit, [p.code]: { ...e, gb: x.target.value } })} aria-label="Storage GB" /></td>
                    <td className="table-td"><input className="input w-20 py-1" type="number" min={1} value={e.users} onChange={(x) => setEdit({ ...edit, [p.code]: { ...e, users: x.target.value } })} aria-label="Users" /></td>
                  </>
                ) : (
                  <>
                    <td className="table-td">{p.customPricing ? 'Custom' : formatInr(p.pricePaise)}</td>
                    <td className="table-td">{formatBytes(p.storageLimitBytes, 0)}</td>
                    <td className="table-td">{p.maxUsers}</td>
                  </>
                )}
                <td className="table-td">
                  <input type="checkbox" className="h-4 w-4 accent-teal-600" checked={p.active} disabled={p.code === 'FREE'} aria-label={`${p.name} active`}
                    onChange={(x) => save.mutate({ code: p.code, body: { active: x.target.checked } })} />
                </td>
                <td className="table-td text-right">
                  {e ? (
                    <span className="flex justify-end gap-1">
                      <button className="btn-ghost py-1" onClick={() => setEdit((s) => { const n = { ...s }; delete n[p.code]; return n; })}>Cancel</button>
                      <button className="btn-primary py-1" onClick={() => save.mutate({ code: p.code, body: { pricePaise: Math.round(Number(e.price) * 100), storageLimitBytes: Math.round(Number(e.gb) * GB), maxUsers: Number(e.users) } })}>Save</button>
                    </span>
                  ) : (
                    <button className="btn-ghost py-1" onClick={() => setEdit({ ...edit, [p.code]: { price: String(p.pricePaise / 100), gb: String(Math.round(p.storageLimitBytes / GB)), users: String(p.maxUsers) } })}>Edit</button>
                  )}
                </td>
              </tr>
            );
          })}
        </tbody>
      </table>
      <p className="border-t border-slate-100 px-4 py-2 text-xs text-slate-500">Changes apply to all customers on the plan immediately. Price changes apply from their next renewal.</p>
    </div>
  );
}

function Payments() {
  const [page, setPage] = useState(0);
  const { data } = useQuery({ queryKey: ['admin', 'payments', page], queryFn: () => api<Page<{ payment: Payment; tenant: string }>>(`/admin/payments?page=${page}`) });
  return (
    <div className="space-y-3">
      <div className="card overflow-x-auto">
        <table className="w-full min-w-[800px]">
          <thead className="border-b border-slate-200"><tr><th className="table-th">Date</th><th className="table-th">Customer</th><th className="table-th">Plan</th><th className="table-th">Amount</th><th className="table-th">Gateway</th><th className="table-th">Status</th></tr></thead>
          <tbody className="divide-y divide-slate-100">
            {data?.items.map(({ payment: p, tenant }) => (
              <tr key={p.id}>
                <td className="table-td text-slate-500">{formatDate(p.createdAt, true)}</td>
                <td className="table-td">{tenant}</td>
                <td className="table-td">{p.planName}</td>
                <td className="table-td">{formatInr(p.amountPaise)}</td>
                <td className="table-td text-slate-500">{p.gateway}<p className="font-mono text-xs text-slate-400">{p.gatewayOrderId}</p></td>
                <td className="table-td"><StatusBadge status={p.status} /></td>
              </tr>
            ))}
            {data && !data.items.length && <tr><td colSpan={6} className="table-td text-center text-slate-500">No payments yet</td></tr>}
          </tbody>
        </table>
      </div>
      {data && data.total > data.size && (
        <div className="flex justify-end gap-2">
          <button className="btn-secondary py-1" disabled={page === 0} onClick={() => setPage(page - 1)}>Previous</button>
          <button className="btn-secondary py-1" disabled={(page + 1) * data.size >= data.total} onClick={() => setPage(page + 1)}>Next</button>
        </div>
      )}
    </div>
  );
}

interface Ticket { id: string; subject: string; message: string; status: string; createdAt: string; email: string | null; tenant: string | null }

function SupportQueue() {
  const qc = useQueryClient();
  const { data } = useQuery({ queryKey: ['admin', 'support'], queryFn: () => api<Ticket[]>('/admin/support') });
  const update = useMutation({
    mutationFn: ({ id, status }: { id: string; status: string }) => api(`/admin/support/${id}`, { method: 'PATCH', body: { status } }),
    onSuccess: () => void qc.invalidateQueries({ queryKey: ['admin', 'support'] }),
    onError: (e) => toast.error(errorMessage(e)),
  });
  return (
    <div className="card divide-y divide-slate-100">
      {data?.map((t) => (
        <div key={t.id} className="flex flex-wrap items-start gap-4 px-5 py-4 text-sm">
          <div className="min-w-0 flex-1">
            <p className="font-medium text-slate-800">{t.subject}</p>
            <p className="text-xs text-slate-500">{t.email} · {t.tenant} · {formatDate(t.createdAt, true)}</p>
            <p className="mt-2 whitespace-pre-wrap text-slate-600">{t.message}</p>
          </div>
          <select className="input w-40 py-1" value={t.status} onChange={(e) => update.mutate({ id: t.id, status: e.target.value })} aria-label="Ticket status">
            <option value="OPEN">Open</option><option value="IN_PROGRESS">In progress</option><option value="RESOLVED">Resolved</option>
          </select>
        </div>
      ))}
      {data && !data.length && <p className="px-5 py-6 text-center text-sm text-slate-500">No support requests</p>}
    </div>
  );
}
