import { useAuth } from '../store/auth';
import type { AuthResponse } from '../types';

export const API_BASE = '/api/v1';

export class ApiError extends Error {
  constructor(
    public status: number,
    public code: string,
    message: string,
    public details?: Record<string, unknown>,
  ) {
    super(message);
  }
}

interface Options {
  method?: string;
  body?: unknown;
  auth?: boolean;
  idempotencyKey?: string;
  signal?: AbortSignal;
}

let refreshing: Promise<boolean> | null = null;

/** Rotates the refresh token (HttpOnly cookie) and stores the new short-lived access token in memory. */
export function refreshSession(): Promise<boolean> {
  if (!refreshing) {
    refreshing = fetch(`${API_BASE}/auth/refresh`, {
      method: 'POST',
      credentials: 'include',
      headers: { 'X-CloudVault-Client': 'web' },
    })
      .then(async (res) => {
        if (!res.ok) return false;
        const data = (await res.json()) as AuthResponse;
        useAuth.getState().setSession(data);
        return true;
      })
      .catch(() => false)
      .finally(() => {
        refreshing = null;
      });
  }
  return refreshing;
}

export async function restoreSession() {
  const ok = await refreshSession();
  if (!ok) useAuth.getState().clear();
}

async function parseError(res: Response): Promise<ApiError> {
  try {
    const body = await res.json();
    const e = body?.error;
    if (e) return new ApiError(res.status, e.code, e.message, e.details);
  } catch {
    /* non-JSON error */
  }
  return new ApiError(res.status, 'HTTP_' + res.status, res.status >= 500 ? 'Server error. Please try again.' : 'Request failed');
}

export async function api<T = unknown>(path: string, opts: Options = {}): Promise<T> {
  const { method = 'GET', body, auth = true, idempotencyKey, signal } = opts;
  const send = () => {
    const headers: Record<string, string> = {};
    if (body !== undefined) headers['Content-Type'] = 'application/json';
    const token = useAuth.getState().accessToken;
    if (auth && token) headers['Authorization'] = `Bearer ${token}`;
    if (idempotencyKey) headers['Idempotency-Key'] = idempotencyKey;
    return fetch(`${API_BASE}${path}`, {
      method,
      headers,
      body: body === undefined ? undefined : JSON.stringify(body),
      credentials: 'include',
      signal,
    });
  };
  let res = await send();
  if (res.status === 401 && auth) {
    const err = await parseError(res.clone());
    if (['TOKEN_INVALID', 'UNAUTHENTICATED'].includes(err.code) && (await refreshSession())) {
      res = await send();
    } else if (['TOKEN_INVALID', 'UNAUTHENTICATED', 'SESSION_REVOKED', 'ACCOUNT_DISABLED'].includes(err.code)) {
      useAuth.getState().clear();
      throw err;
    }
  }
  if (!res.ok) throw await parseError(res);
  if (res.status === 204) return undefined as T;
  const text = await res.text();
  return (text ? JSON.parse(text) : undefined) as T;
}

export async function logout() {
  try {
    await fetch(`${API_BASE}/auth/logout`, { method: 'POST', credentials: 'include' });
  } finally {
    useAuth.getState().clear();
  }
}

export function errorMessage(e: unknown): string {
  if (e instanceof ApiError) return e.message;
  if (e instanceof Error) return e.message;
  return 'Something went wrong';
}
