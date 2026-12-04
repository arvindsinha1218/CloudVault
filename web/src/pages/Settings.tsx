import { useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Monitor, ShieldCheck } from 'lucide-react';
import QRCode from 'qrcode';
import { api, errorMessage, logout } from '../services/api';
import type { Me } from '../types';
import { useAuth } from '../store/auth';
import { toast } from '../store/ui';
import { Modal } from '../components/common/Modal';
import { StatusBadge } from '../components/common/Badges';
import { formatDate, formatRelative, cx } from '../utils/format';

type Tab = 'profile' | 'security' | 'devices' | 'notifications' | 'support';
const tabs: [Tab, string][] = [['profile', 'Profile'], ['security', 'Security'], ['devices', 'Devices'], ['notifications', 'Notifications'], ['support', 'Help & support']];

export default function Settings() {
  const [tab, setTab] = useState<Tab>('profile');
  return (
    <div className="mx-auto max-w-4xl p-4 lg:p-6">
      <h1 className="page-title mb-5">Settings</h1>
      <div className="mb-6 flex gap-1 overflow-x-auto border-b border-slate-200" role="tablist">
        {tabs.map(([t, label]) => (
          <button key={t} role="tab" aria-selected={tab === t} onClick={() => setTab(t)}
            className={cx('-mb-px whitespace-nowrap border-b-2 px-4 py-2 text-sm font-medium', tab === t ? 'border-teal-600 text-teal-700' : 'border-transparent text-slate-500 hover:text-slate-800')}>
            {label}
          </button>
        ))}
      </div>
      {tab === 'profile' && <Profile />}
      {tab === 'security' && <Security />}
      {tab === 'devices' && <Devices />}
      {tab === 'notifications' && <Notifications />}
      {tab === 'support' && <Support />}
    </div>
  );
}

function Profile() {
  const user = useAuth((s) => s.user)!;
  const setUser = useAuth((s) => s.setUser);
  const [name, setName] = useState(user.fullName ?? '');
  const save = useMutation({
    mutationFn: () => api<Me>('/me', { method: 'PATCH', body: { fullName: name.trim() } }),
    onSuccess: (u) => { setUser(u); toast.success('Profile saved'); },
    onError: (e) => toast.error(errorMessage(e)),
  });
  return (
    <form className="card max-w-lg space-y-4 p-6" onSubmit={(e) => { e.preventDefault(); save.mutate(); }}>
      <div><label className="label" htmlFor="name">Full name</label><input id="name" className="input" value={name} onChange={(e) => setName(e.target.value)} maxLength={200} /></div>
      <div><label className="label" htmlFor="em">Email</label><input id="em" className="input bg-slate-50" value={user.email} disabled /></div>
      <button className="btn-primary" disabled={save.isPending}>Save changes</button>
    </form>
  );
}

function Security() {
  const user = useAuth((s) => s.user)!;
  const setUser = useAuth((s) => s.setUser);
  const [pw, setPw] = useState({ currentPassword: '', newPassword: '' });
  const [setup, setSetup] = useState<{ secret: string; qr: string } | null>(null);
  const [code, setCode] = useState('');
  const [disabling, setDisabling] = useState(false);
  const [disablePw, setDisablePw] = useState('');
  const change = useMutation({
    mutationFn: () => api('/me/password', { method: 'POST', body: pw }),
    onSuccess: () => { setPw({ currentPassword: '', newPassword: '' }); toast.success('Password changed. Other devices were signed out.'); },
    onError: (e) => toast.error(errorMessage(e)),
  });
  const start = useMutation({
    mutationFn: () => api<{ secret: string; otpauthUrl: string }>('/me/mfa/setup', { method: 'POST' }),
    onSuccess: async (r) => setSetup({ secret: r.secret, qr: await QRCode.toDataURL(r.otpauthUrl, { margin: 1, width: 200 }) }),
    onError: (e) => toast.error(errorMessage(e)),
  });
  const enable = useMutation({
    mutationFn: () => api<Me>('/me/mfa/enable', { method: 'POST', body: { code } }),
    onSuccess: (u) => { setUser(u); setSetup(null); setCode(''); toast.success('Two-step verification is on'); },
    onError: (e) => toast.error(errorMessage(e)),
  });
  const disable = useMutation({
    mutationFn: () => api<Me>('/me/mfa/disable', { method: 'POST', body: { code, password: disablePw } }),
    onSuccess: (u) => { setUser(u); setDisabling(false); setCode(''); setDisablePw(''); toast.success('Two-step verification is off'); },
    onError: (e) => toast.error(errorMessage(e)),
  });
  return (
    <div className="space-y-6">
      <form className="card max-w-lg space-y-4 p-6" onSubmit={(e) => { e.preventDefault(); change.mutate(); }}>
        <h2 className="font-semibold text-navy-900">Change password</h2>
        <div><label className="label" htmlFor="cur">Current password</label><input id="cur" type="password" autoComplete="current-password" className="input" value={pw.currentPassword} onChange={(e) => setPw({ ...pw, currentPassword: e.target.value })} required /></div>
        <div><label className="label" htmlFor="new">New password</label><input id="new" type="password" autoComplete="new-password" minLength={10} className="input" value={pw.newPassword} onChange={(e) => setPw({ ...pw, newPassword: e.target.value })} required />
          <p className="mt-1 text-xs text-slate-500">At least 10 characters with a letter and a number.</p></div>
        <button className="btn-primary" disabled={change.isPending}>Update password</button>
      </form>

      <div className="card max-w-lg p-6">
        <div className="flex items-start gap-3">
          <ShieldCheck className={cx('h-6 w-6', user.mfaEnabled ? 'text-emerald-600' : 'text-slate-400')} />
          <div className="flex-1">
            <h2 className="font-semibold text-navy-900">Two-step verification</h2>
            <p className="mt-1 text-sm text-slate-500">{user.mfaEnabled ? 'On. You\'ll enter a code from your authenticator app when you sign in.' : 'Add a second step at sign-in using an authenticator app (Google Authenticator, Microsoft Authenticator, 1Password…).'}</p>
          </div>
        </div>
        <div className="mt-4">
          {user.mfaEnabled
            ? <button className="btn-secondary" onClick={() => setDisabling(true)}>Turn off</button>
            : <button className="btn-primary" onClick={() => start.mutate()} disabled={start.isPending}>Set up</button>}
        </div>
      </div>

      <Modal open={!!setup} onClose={() => setSetup(null)} title="Set up two-step verification"
        footer={<><button className="btn-secondary" onClick={() => setSetup(null)}>Cancel</button><button className="btn-primary" disabled={code.length !== 6 || enable.isPending} onClick={() => enable.mutate()}>Turn on</button></>}>
        {setup && (
          <div className="space-y-4 text-sm">
            <p>1. Scan this QR code with your authenticator app.</p>
            <img src={setup.qr} alt="Authenticator QR code" className="mx-auto h-48 w-48" />
            <p className="text-center text-xs text-slate-500">Can't scan? Enter this key: <code className="select-all break-all rounded bg-slate-100 px-1">{setup.secret}</code></p>
            <div><label className="label" htmlFor="code">2. Enter the 6-digit code</label>
              <input id="code" className="input tracking-widest" inputMode="numeric" autoComplete="one-time-code" maxLength={6} value={code} onChange={(e) => setCode(e.target.value.replace(/\D/g, ''))} /></div>
          </div>
        )}
      </Modal>
      <Modal open={disabling} onClose={() => setDisabling(false)} title="Turn off two-step verification"
        footer={<><button className="btn-secondary" onClick={() => setDisabling(false)}>Cancel</button><button className="btn-danger" disabled={code.length !== 6 || !disablePw || disable.isPending} onClick={() => disable.mutate()}>Turn off</button></>}>
        <div className="space-y-4">
          <div><label className="label" htmlFor="dpw">Password</label><input id="dpw" type="password" className="input" value={disablePw} onChange={(e) => setDisablePw(e.target.value)} /></div>
          <div><label className="label" htmlFor="dcode">Authenticator code</label><input id="dcode" className="input tracking-widest" inputMode="numeric" maxLength={6} value={code} onChange={(e) => setCode(e.target.value.replace(/\D/g, ''))} /></div>
        </div>
      </Modal>
    </div>
  );
}

interface Session { id: string; userAgent: string | null; ipAddress: string | null; createdAt: string; lastUsedAt: string; current: boolean }

function describeAgent(ua: string | null) {
  if (!ua) return 'Unknown device';
  const browser = /Edg\//.test(ua) ? 'Edge' : /Chrome\//.test(ua) ? 'Chrome' : /Firefox\//.test(ua) ? 'Firefox' : /Safari\//.test(ua) ? 'Safari' : 'Browser';
  const os = /Windows/.test(ua) ? 'Windows' : /Mac OS/.test(ua) ? 'macOS' : /Android/.test(ua) ? 'Android' : /iPhone|iPad/.test(ua) ? 'iOS' : /Linux/.test(ua) ? 'Linux' : '';
  return os ? `${browser} on ${os}` : browser;
}

function Devices() {
  const qc = useQueryClient();
  const { data } = useQuery({ queryKey: ['sessions'], queryFn: () => api<Session[]>('/me/sessions') });
  const revoke = useMutation({
    mutationFn: (s: Session) => api(`/me/sessions/${s.id}`, { method: 'DELETE' }),
    onSuccess: (_d, s) => {
      if (s.current) void logout();
      else { toast.success('Device signed out'); void qc.invalidateQueries({ queryKey: ['sessions'] }); }
    },
    onError: (e) => toast.error(errorMessage(e)),
  });
  return (
    <div className="card divide-y divide-slate-100">
      {data?.map((s) => (
        <div key={s.id} className="flex items-center gap-4 px-5 py-4">
          <Monitor className="h-6 w-6 text-slate-400" />
          <div className="flex-1 text-sm">
            <p className="font-medium text-slate-800">{describeAgent(s.userAgent)} {s.current && <span className="ml-1 rounded bg-teal-50 px-1.5 py-0.5 text-xs text-teal-700">This device</span>}</p>
            <p className="text-slate-500">{s.ipAddress ?? 'Unknown IP'} · Active {formatRelative(s.lastUsedAt)} · Signed in {formatDate(s.createdAt)}</p>
          </div>
          <button className="btn-ghost text-red-600" onClick={() => revoke.mutate(s)}>{s.current ? 'Sign out' : 'Revoke'}</button>
        </div>
      ))}
    </div>
  );
}

const prefLabels: [string, string, string][] = [
  ['email', 'Email notifications', 'Receive emails from CloudVault. Security alerts are always sent.'],
  ['shareActivity', 'Sharing activity', 'When someone shares a file with you or invites you to a workspace.'],
  ['billing', 'Billing', 'Payment receipts, failed payments and renewal reminders.'],
  ['storageAlerts', 'Storage alerts', 'When you are close to your storage limit.'],
];

function Notifications() {
  const user = useAuth((s) => s.user)!;
  const setUser = useAuth((s) => s.setUser);
  const inbox = useQuery({ queryKey: ['notifications'], queryFn: () => api<{ id: string; subject: string; body: string; createdAt: string }[]>('/me/notifications') });
  const save = useMutation({
    mutationFn: (prefs: Record<string, boolean>) => api<Me>('/me', { method: 'PATCH', body: { notificationPrefs: prefs } }),
    onSuccess: (u) => setUser(u),
    onError: (e) => toast.error(errorMessage(e)),
  });
  return (
    <div className="space-y-6">
      <div className="card divide-y divide-slate-100">
        {prefLabels.map(([key, label, desc]) => (
          <label key={key} className="flex cursor-pointer items-center gap-4 px-5 py-4">
            <div className="flex-1"><p className="text-sm font-medium text-slate-800">{label}</p><p className="text-xs text-slate-500">{desc}</p></div>
            <input type="checkbox" className="h-5 w-5 accent-teal-600" checked={user.notificationPrefs[key] !== false}
              onChange={(e) => save.mutate({ ...user.notificationPrefs, [key]: e.target.checked })} />
          </label>
        ))}
      </div>
      <div className="card">
        <h2 className="border-b border-slate-200 px-5 py-3 text-sm font-semibold text-navy-900">Recent notifications</h2>
        <ul className="divide-y divide-slate-100">
          {inbox.data?.map((n) => (
            <li key={n.id} className="px-5 py-3 text-sm"><p className="font-medium text-slate-800">{n.subject}</p><p className="text-slate-500">{n.body}</p><p className="mt-0.5 text-xs text-slate-400">{formatRelative(n.createdAt)}</p></li>
          ))}
          {inbox.data && !inbox.data.length && <li className="px-5 py-6 text-center text-sm text-slate-500">Nothing yet</li>}
        </ul>
      </div>
    </div>
  );
}

function Support() {
  const qc = useQueryClient();
  const [form, setForm] = useState({ subject: '', message: '' });
  const tickets = useQuery({ queryKey: ['tickets'], queryFn: () => api<{ id: string; subject: string; status: string; createdAt: string }[]>('/me/support') });
  const send = useMutation({
    mutationFn: () => api('/me/support', { method: 'POST', body: form }),
    onSuccess: () => { setForm({ subject: '', message: '' }); toast.success('Request sent. We\'ll reply by email.'); void qc.invalidateQueries({ queryKey: ['tickets'] }); },
    onError: (e) => toast.error(errorMessage(e)),
  });
  return (
    <div className="grid gap-6 md:grid-cols-2">
      <form className="card space-y-4 p-6" onSubmit={(e) => { e.preventDefault(); send.mutate(); }}>
        <h2 className="font-semibold text-navy-900">Contact support</h2>
        <div><label className="label" htmlFor="subj">Subject</label><input id="subj" className="input" maxLength={300} value={form.subject} onChange={(e) => setForm({ ...form, subject: e.target.value })} required /></div>
        <div><label className="label" htmlFor="msg">How can we help?</label><textarea id="msg" className="input min-h-32" maxLength={5000} value={form.message} onChange={(e) => setForm({ ...form, message: e.target.value })} required /></div>
        <button className="btn-primary" disabled={send.isPending}>Send</button>
      </form>
      <div className="card">
        <h2 className="border-b border-slate-200 px-5 py-3 text-sm font-semibold text-navy-900">Your requests</h2>
        <ul className="divide-y divide-slate-100">
          {tickets.data?.map((t) => (
            <li key={t.id} className="flex items-center justify-between px-5 py-3 text-sm"><span><span className="font-medium">{t.subject}</span><br /><span className="text-xs text-slate-400">{formatDate(t.createdAt)}</span></span><StatusBadge status={t.status} /></li>
          ))}
          {tickets.data && !tickets.data.length && <li className="px-5 py-6 text-center text-sm text-slate-500">No requests yet</li>}
        </ul>
      </div>
    </div>
  );
}

