import { useEffect, useState } from 'react';
import { NavLink, Outlet, useLocation, useNavigate } from 'react-router-dom';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import {
  BarChart3, Clock, CreditCard, HardDrive, Link2, LogOut, Menu as MenuIcon, Search, Settings, Shield, Star, Trash2, Users, Users2, X,
  ChevronDown, Plus, Check, Mail,
} from 'lucide-react';
import { Logo } from '../common/Logo';
import { SidebarUsage } from '../common/UsageMeter';
import { UploadPanel } from '../upload/UploadPanel';
import { PromptDialog } from '../common/PromptDialog';
import { api, errorMessage, logout } from '../../services/api';
import { useAuth } from '../../store/auth';
import { useUi, toast } from '../../store/ui';
import type { AuthResponse, Invitation, Tenant } from '../../types';
import { cx } from '../../utils/format';

const primary = [
  { to: '/drive', label: 'My Drive', icon: HardDrive },
  { to: '/shared', label: 'Shared with me', icon: Users2 },
  { to: '/recent', label: 'Recent', icon: Clock },
  { to: '/starred', label: 'Starred', icon: Star },
  { to: '/trash', label: 'Trash', icon: Trash2 },
];
const secondary = [
  { to: '/storage', label: 'Storage', icon: BarChart3 },
  { to: '/sharing', label: 'Sharing', icon: Link2 },
  { to: '/team', label: 'Team', icon: Users },
  { to: '/billing', label: 'Billing', icon: CreditCard },
  { to: '/settings', label: 'Settings', icon: Settings },
];

export function AppLayout() {
  const { user, tenant } = useAuth();
  const { sidebarOpen, setSidebarOpen } = useUi();
  const location = useLocation();
  const navigate = useNavigate();
  const [q, setQ] = useState('');

  useEffect(() => setSidebarOpen(false), [location.pathname, setSidebarOpen]);

  const nav = (items: typeof primary) =>
    items.map(({ to, label, icon: Icon }) => (
      <NavLink
        key={to}
        to={to}
        className={({ isActive }) =>
          cx(
            'flex items-center gap-3 rounded-lg px-3 py-2 text-sm font-medium transition',
            isActive || (to === '/drive' && location.pathname.startsWith('/drive'))
              ? 'bg-teal-50 text-teal-800'
              : 'text-slate-600 hover:bg-slate-100 hover:text-slate-900',
          )
        }
      >
        <Icon className="h-4.5 w-4.5 h-[18px] w-[18px]" /> {label}
      </NavLink>
    ));

  return (
    <div className="flex h-full">
      {sidebarOpen && <div className="fixed inset-0 z-30 bg-slate-900/40 lg:hidden" onClick={() => setSidebarOpen(false)} />}
      <aside
        className={cx(
          'fixed inset-y-0 left-0 z-40 flex w-64 flex-col border-r border-slate-200 bg-white transition-transform lg:static lg:translate-x-0',
          sidebarOpen ? 'translate-x-0' : '-translate-x-full',
        )}
        aria-label="Main navigation"
      >
        <div className="flex h-16 items-center justify-between px-5">
          <Logo to="/drive" />
          <button className="btn-ghost p-1 lg:hidden" onClick={() => setSidebarOpen(false)} aria-label="Close menu">
            <X className="h-5 w-5" />
          </button>
        </div>
        <nav className="flex-1 space-y-6 overflow-y-auto px-3 py-2">
          <div className="space-y-0.5">{nav(primary)}</div>
          <div className="space-y-0.5">
            <p className="px-3 pb-1 text-[11px] font-semibold uppercase tracking-wider text-slate-400">Workspace</p>
            {nav(secondary)}
            {user?.platformRole === 'ADMIN' && nav([{ to: '/admin', label: 'Admin', icon: Shield }])}
          </div>
        </nav>
        <div className="border-t border-slate-200 p-3">
          <SidebarUsage />
        </div>
      </aside>

      <div className="flex min-w-0 flex-1 flex-col">
        <header className="flex h-16 shrink-0 items-center gap-3 border-b border-slate-200 bg-white px-4 lg:px-6">
          <button className="btn-ghost p-1.5 lg:hidden" onClick={() => setSidebarOpen(true)} aria-label="Open menu">
            <MenuIcon className="h-5 w-5" />
          </button>
          <form
            className="relative min-w-0 max-w-xl flex-1"
            role="search"
            onSubmit={(e) => {
              e.preventDefault();
              if (q.trim()) navigate(`/search?q=${encodeURIComponent(q.trim())}`);
            }}
          >
            <Search className="pointer-events-none absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-slate-400" />
            <input className="input rounded-full bg-slate-100 pl-9 border-transparent" placeholder="Search files and folders" value={q}
              onChange={(e) => setQ(e.target.value)} aria-label="Search files and folders" />
          </form>
          <div className="ml-auto flex items-center gap-2">
            <WorkspaceSwitcher current={tenant} />
            <div className="hidden text-right sm:block">
              <p className="text-sm font-medium leading-tight text-slate-800">{user?.fullName ?? user?.email}</p>
              <p className="text-xs leading-tight text-slate-500">{user?.email}</p>
            </div>
            <button className="btn-ghost p-2" onClick={() => void logout().then(() => navigate('/login'))} aria-label="Sign out" title="Sign out">
              <LogOut className="h-4.5 h-[18px] w-[18px]" />
            </button>
          </div>
        </header>
        <InvitationsBanner />
        <main className="min-h-0 flex-1 overflow-y-auto">
          <Outlet />
        </main>
      </div>
      <UploadPanel />
    </div>
  );
}

function WorkspaceSwitcher({ current }: { current: Tenant | null }) {
  const [open, setOpen] = useState(false);
  const [creating, setCreating] = useState(false);
  const qc = useQueryClient();
  const navigate = useNavigate();
  const setSession = useAuth((s) => s.setSession);
  const { data: tenants } = useQuery({ queryKey: ['tenants'], queryFn: () => api<Tenant[]>('/tenants'), enabled: open });
  const switchTo = useMutation({
    mutationFn: (tenantId: string) => api<AuthResponse>('/auth/switch-tenant', { method: 'POST', body: { tenantId } }),
    onSuccess: (r) => {
      setSession(r);
      qc.clear();
      setOpen(false);
      navigate('/drive');
      toast.success(`Switched to ${r.tenant.name}`);
    },
    onError: (e) => toast.error(errorMessage(e)),
  });
  const create = useMutation({
    mutationFn: (name: string) => api<AuthResponse>('/tenants', { method: 'POST', body: { name } }),
    onSuccess: (r) => {
      setSession(r);
      qc.clear();
      setCreating(false);
      setOpen(false);
      navigate('/team');
      toast.success(`Business workspace "${r.tenant.name}" created`);
    },
    onError: (e) => toast.error(errorMessage(e)),
  });
  return (
    <div className="relative">
      <button className="btn-secondary max-w-[140px] py-1.5 sm:max-w-[220px]" onClick={() => setOpen((o) => !o)} aria-haspopup="listbox" aria-expanded={open}>
        <span className="truncate">{current?.name}</span>
        <ChevronDown className="h-4 w-4 shrink-0" />
      </button>
      {open && (
        <div className="absolute right-0 z-40 mt-1 w-72 rounded-xl border border-slate-200 bg-white p-1.5 shadow-lg" role="listbox">
          <p className="px-2.5 py-1.5 text-xs font-semibold uppercase tracking-wide text-slate-400">Workspaces</p>
          {(tenants ?? []).map((t) => (
            <button key={t.id} role="option" aria-selected={t.id === current?.id}
              className="flex w-full items-center gap-2 rounded-lg px-2.5 py-2 text-left text-sm hover:bg-slate-50"
              onClick={() => (t.id === current?.id ? setOpen(false) : switchTo.mutate(t.id))}>
              <span className="flex-1">
                <span className="block font-medium text-slate-800">{t.name}</span>
                <span className="text-xs text-slate-500">{t.type === 'BUSINESS' ? 'Business' : 'Personal'} · {t.planName} · {t.role.toLowerCase()}</span>
              </span>
              {t.id === current?.id && <Check className="h-4 w-4 text-teal-600" />}
            </button>
          ))}
          <div className="my-1 border-t border-slate-100" />
          <button className="flex w-full items-center gap-2 rounded-lg px-2.5 py-2 text-sm text-teal-700 hover:bg-teal-50" onClick={() => setCreating(true)}>
            <Plus className="h-4 w-4" /> Create business workspace
          </button>
        </div>
      )}
      <PromptDialog open={creating} title="Create business workspace" label="Organisation name" confirmLabel="Create"
        busy={create.isPending} onSubmit={(name) => create.mutate(name)} onClose={() => setCreating(false)} />
    </div>
  );
}

function InvitationsBanner() {
  const qc = useQueryClient();
  const setSession = useAuth((s) => s.setSession);
  const { data } = useQuery({ queryKey: ['my-invitations'], queryFn: () => api<Invitation[]>('/invitations'), refetchInterval: 60_000 });
  const respond = useMutation({
    mutationFn: async ({ id, accept }: { id: string; accept: boolean }) => {
      await api(`/invitations/${id}/${accept ? 'accept' : 'decline'}`, { method: 'POST' });
      if (accept) {
        const inv = data?.find((i) => i.id === id);
        if (inv) return api<AuthResponse>('/auth/switch-tenant', { method: 'POST', body: { tenantId: inv.tenantId } });
      }
      return null;
    },
    onSuccess: (r) => {
      if (r) {
        setSession(r);
        qc.clear();
        toast.success(`You joined ${r.tenant.name}`);
      } else qc.invalidateQueries({ queryKey: ['my-invitations'] });
    },
    onError: (e) => toast.error(errorMessage(e)),
  });
  if (!data?.length) return null;
  return (
    <div className="space-y-1 border-b border-teal-200 bg-teal-50 px-4 py-2 lg:px-6">
      {data.map((i) => (
        <div key={i.id} className="flex flex-wrap items-center gap-2 text-sm text-teal-900">
          <Mail className="h-4 w-4" />
          <span className="flex-1"><b>{i.invitedBy}</b> invited you to join <b>{i.tenantName}</b> as {i.role.toLowerCase()}.</span>
          <button className="btn-primary py-1" onClick={() => respond.mutate({ id: i.id, accept: true })} disabled={respond.isPending}>Accept</button>
          <button className="btn-ghost py-1" onClick={() => respond.mutate({ id: i.id, accept: false })} disabled={respond.isPending}>Decline</button>
        </div>
      ))}
    </div>
  );
}
