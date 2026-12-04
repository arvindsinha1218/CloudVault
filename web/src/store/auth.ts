import { create } from 'zustand';
import type { AuthResponse, Me, Tenant } from '../types';

interface AuthState {
  status: 'loading' | 'authed' | 'anon';
  accessToken: string | null;
  user: Me | null;
  tenant: Tenant | null;
  setSession: (r: Pick<AuthResponse, 'accessToken' | 'user' | 'tenant'>) => void;
  setUser: (u: Me) => void;
  clear: () => void;
}

export const useAuth = create<AuthState>((set) => ({
  status: 'loading',
  accessToken: null,
  user: null,
  tenant: null,
  setSession: (r) => set({ status: 'authed', accessToken: r.accessToken, user: r.user, tenant: r.tenant }),
  setUser: (user) => set({ user }),
  clear: () => set({ status: 'anon', accessToken: null, user: null, tenant: null }),
}));

export const canWrite = (t: Tenant | null) => !!t && t.role !== 'VIEWER';
export const isTenantAdmin = (t: Tenant | null) => !!t && (t.role === 'OWNER' || t.role === 'ADMIN');
