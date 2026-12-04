import { useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Copy, Lock, Trash2, UserPlus } from 'lucide-react';
import { z } from 'zod';
import { Modal } from '../common/Modal';
import { StatusBadge } from '../common/Badges';
import { api, errorMessage } from '../../services/api';
import { toast } from '../../store/ui';
import { useQuery as useQ } from '@tanstack/react-query';
import type { FileItem, FilePermission, ShareLink } from '../../types';
import { formatDate, cx } from '../../utils/format';

const linkSchema = z.object({
  expiresInDays: z.number().int().min(1).max(365),
  password: z.string().min(4, 'Password must be at least 4 characters').max(128).optional(),
  maxDownloads: z.number().int().min(1).max(100000).optional(),
});

export function ShareDialog({ file, onClose }: { file: FileItem; onClose: () => void }) {
  const [tab, setTab] = useState<'link' | 'people'>('link');
  return (
    <Modal open onClose={onClose} title={`Share "${file.name}"`} size="lg">
      <div className="mb-4 flex gap-1 rounded-lg bg-slate-100 p-1" role="tablist">
        {(['link', 'people'] as const).map((t) => (
          <button key={t} role="tab" aria-selected={tab === t} onClick={() => setTab(t)}
            className={cx('flex-1 rounded-md px-3 py-1.5 text-sm font-medium', tab === t ? 'bg-white shadow-sm text-navy-900' : 'text-slate-600')}>
            {t === 'link' ? 'Share link' : 'People'}
          </button>
        ))}
      </div>
      {tab === 'link' ? <LinkTab file={file} /> : <PeopleTab file={file} />}
    </Modal>
  );
}

function LinkTab({ file }: { file: FileItem }) {
  const qc = useQueryClient();
  const [days, setDays] = useState(7);
  const [password, setPassword] = useState('');
  const [maxDownloads, setMaxDownloads] = useState('');
  const [created, setCreated] = useState<ShareLink | null>(null);
  const { data: quota } = useQ({ queryKey: ['quota'], queryFn: () => api<{ passwordLinks: boolean; maxShareLinks: number }>('/storage/quota') });
  const links = useQuery({ queryKey: ['links', file.id], queryFn: () => api<ShareLink[]>(`/shares?fileId=${file.id}`) });
  const create = useMutation({
    mutationFn: () => {
      const body = linkSchema.parse({
        expiresInDays: days,
        password: password || undefined,
        maxDownloads: maxDownloads ? Number(maxDownloads) : undefined,
      });
      return api<ShareLink>(`/files/${file.id}/share`, { method: 'POST', body });
    },
    onSuccess: (l) => {
      setCreated(l);
      setPassword('');
      void qc.invalidateQueries({ queryKey: ['links'] });
    },
    onError: (e) => toast.error(e instanceof z.ZodError ? e.issues[0].message : errorMessage(e)),
  });
  const revoke = useMutation({
    mutationFn: (id: string) => api(`/shares/${id}`, { method: 'DELETE' }),
    onSuccess: () => {
      toast.success('Link revoked');
      void qc.invalidateQueries({ queryKey: ['links'] });
    },
    onError: (e) => toast.error(errorMessage(e)),
  });
  const copy = (url: string) => navigator.clipboard.writeText(url).then(() => toast.success('Link copied'));
  return (
    <div className="space-y-5">
      {file.scanStatus !== 'CLEAN' && (
        <p className="rounded-lg bg-amber-50 px-3 py-2 text-sm text-amber-800">
          Recipients can open the link once the security scan finishes.
        </p>
      )}
      <form className="grid gap-3 sm:grid-cols-3" onSubmit={(e) => { e.preventDefault(); create.mutate(); }}>
        <div>
          <label className="label" htmlFor="exp">Expires after</label>
          <select id="exp" className="input" value={days} onChange={(e) => setDays(Number(e.target.value))}>
            {[1, 7, 30, 90, 365].map((d) => <option key={d} value={d}>{d} day{d > 1 ? 's' : ''}</option>)}
          </select>
        </div>
        <div>
          <label className="label" htmlFor="pw">Password {quota && !quota.passwordLinks && <span className="text-xs text-slate-400">(paid plans)</span>}</label>
          <input id="pw" type="password" className="input" value={password} onChange={(e) => setPassword(e.target.value)}
            disabled={quota ? !quota.passwordLinks : false} placeholder="Optional" autoComplete="new-password" />
        </div>
        <div>
          <label className="label" htmlFor="maxdl">Download limit</label>
          <input id="maxdl" type="number" min={1} className="input" value={maxDownloads} onChange={(e) => setMaxDownloads(e.target.value)} placeholder="Unlimited" />
        </div>
        <div className="sm:col-span-3">
          <button className="btn-primary" disabled={create.isPending}>Create link</button>
        </div>
      </form>
      {created?.url && (
        <div className="rounded-xl border border-teal-200 bg-teal-50 p-3">
          <p className="mb-2 text-sm font-medium text-teal-900">Link created. Copy it now. For security, CloudVault can't show it again.</p>
          <div className="flex gap-2">
            <input className="input font-mono text-xs" readOnly value={created.url} onFocus={(e) => e.target.select()} aria-label="Share link" />
            <button className="btn-dark" onClick={() => copy(created.url!)}><Copy className="h-4 w-4" /> Copy</button>
          </div>
        </div>
      )}
      <div>
        <h3 className="mb-2 text-sm font-semibold text-slate-700">Links for this file</h3>
        {!links.data?.length ? (
          <p className="text-sm text-slate-500">No links yet.</p>
        ) : (
          <ul className="divide-y divide-slate-100 rounded-lg border border-slate-200">
            {links.data.map((l) => (
              <li key={l.id} className="flex items-center gap-3 px-3 py-2 text-sm">
                <StatusBadge status={l.status} />
                {l.passwordProtected && <Lock className="h-3.5 w-3.5 text-slate-400" aria-label="Password protected" />}
                <span className="flex-1 text-slate-600">
                  Created {formatDate(l.createdAt)} · expires {formatDate(l.expiresAt)} · {l.downloadCount}
                  {l.maxDownloads ? `/${l.maxDownloads}` : ''} downloads
                </span>
                {l.status === 'ACTIVE' && (
                  <button className="btn-ghost p-1 text-red-600" onClick={() => revoke.mutate(l.id)} aria-label="Revoke link" title="Revoke">
                    <Trash2 className="h-4 w-4" />
                  </button>
                )}
              </li>
            ))}
          </ul>
        )}
      </div>
    </div>
  );
}

function PeopleTab({ file }: { file: FileItem }) {
  const qc = useQueryClient();
  const [email, setEmail] = useState('');
  const [permission, setPermission] = useState<'VIEW' | 'EDIT'>('VIEW');
  const perms = useQuery({ queryKey: ['perms', file.id], queryFn: () => api<FilePermission[]>(`/files/${file.id}/permissions`) });
  const grant = useMutation({
    mutationFn: () => {
      const parsed = z.string().email('Enter a valid email').parse(email.trim());
      return api(`/files/${file.id}/permissions`, { method: 'POST', body: { email: parsed, permission } });
    },
    onSuccess: () => {
      setEmail('');
      toast.success('Shared');
      void qc.invalidateQueries({ queryKey: ['perms', file.id] });
    },
    onError: (e) => toast.error(e instanceof z.ZodError ? e.issues[0].message : errorMessage(e)),
  });
  const remove = useMutation({
    mutationFn: (id: string) => api(`/files/${file.id}/permissions/${id}`, { method: 'DELETE' }),
    onSuccess: () => void qc.invalidateQueries({ queryKey: ['perms', file.id] }),
    onError: (e) => toast.error(errorMessage(e)),
  });
  return (
    <div className="space-y-4">
      <form className="flex flex-col gap-2 sm:flex-row" onSubmit={(e) => { e.preventDefault(); grant.mutate(); }}>
        <input className="input flex-1" type="email" placeholder="Email of a CloudVault user" value={email} onChange={(e) => setEmail(e.target.value)} aria-label="Email" />
        <select className="input sm:w-32" value={permission} onChange={(e) => setPermission(e.target.value as 'VIEW' | 'EDIT')} aria-label="Permission">
          <option value="VIEW">Can view</option>
          <option value="EDIT">Can edit</option>
        </select>
        <button className="btn-primary" disabled={grant.isPending}><UserPlus className="h-4 w-4" /> Share</button>
      </form>
      <p className="text-xs text-slate-500">They'll see it under "Shared with me". "Can edit" allows renaming; deletion and re-sharing stay with your workspace.</p>
      {!perms.data?.length ? (
        <p className="text-sm text-slate-500">Not shared with anyone yet.</p>
      ) : (
        <ul className="divide-y divide-slate-100 rounded-lg border border-slate-200">
          {perms.data.map((p) => (
            <li key={p.id} className="flex items-center gap-3 px-3 py-2 text-sm">
              <span className="flex-1"><b className="font-medium">{p.fullName ?? p.email}</b> <span className="text-slate-500">{p.email}</span></span>
              <span className="text-slate-500">{p.permission === 'EDIT' ? 'Can edit' : 'Can view'}</span>
              <button className="btn-ghost p-1 text-red-600" onClick={() => remove.mutate(p.id)} aria-label={`Remove ${p.email}`}><Trash2 className="h-4 w-4" /></button>
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}
