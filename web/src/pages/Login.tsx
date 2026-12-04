import { useState } from 'react';
import { Link, useNavigate, useSearchParams } from 'react-router-dom';
import { AuthCard } from '../components/layout/PublicLayout';
import { api, ApiError, errorMessage } from '../services/api';
import { useAuth } from '../store/auth';
import type { AuthResponse } from '../types';

export default function Login() {
  const [params] = useSearchParams();
  const navigate = useNavigate();
  const setSession = useAuth((s) => s.setSession);
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [totpCode, setTotpCode] = useState('');
  const [needsMfa, setNeedsMfa] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  const submit = async (e: React.FormEvent) => {
    e.preventDefault();
    setBusy(true);
    setError(null);
    try {
      const r = await api<AuthResponse>('/auth/login', { method: 'POST', auth: false, body: { email, password, totpCode: totpCode || undefined } });
      setSession(r);
      const next = params.get('next');
      navigate(next && next.startsWith('/') && !next.startsWith('//') ? next : '/drive', { replace: true });
    } catch (err) {
      if (err instanceof ApiError && err.code === 'MFA_REQUIRED') {
        setNeedsMfa(true);
      } else setError(errorMessage(err));
    } finally {
      setBusy(false);
    }
  };

  return (
    <AuthCard title="Sign in" subtitle={<>New to CloudVault? <Link to="/register" className="font-medium text-teal-700 hover:underline">Create an account</Link></>}>
      <form onSubmit={submit} className="space-y-4" noValidate>
        {error && <p className="rounded-lg bg-red-50 px-3 py-2 text-sm text-red-700" role="alert">{error}</p>}
        <div>
          <label className="label" htmlFor="email">Email</label>
          <input id="email" type="email" autoComplete="email" className="input" value={email} onChange={(e) => setEmail(e.target.value)} required disabled={needsMfa} />
        </div>
        <div>
          <div className="flex items-center justify-between">
            <label className="label" htmlFor="password">Password</label>
            <Link to="/forgot-password" className="mb-1 text-xs font-medium text-teal-700 hover:underline">Forgot password?</Link>
          </div>
          <input id="password" type="password" autoComplete="current-password" className="input" value={password} onChange={(e) => setPassword(e.target.value)} required disabled={needsMfa} />
        </div>
        {needsMfa && (
          <div>
            <label className="label" htmlFor="totp">Authentication code</label>
            <input id="totp" inputMode="numeric" autoComplete="one-time-code" maxLength={6} className="input tracking-[0.4em]" value={totpCode}
              onChange={(e) => setTotpCode(e.target.value.replace(/\D/g, ''))} autoFocus placeholder="123456" />
            <p className="mt-1 text-xs text-slate-500">Enter the 6-digit code from your authenticator app.</p>
          </div>
        )}
        <button className="btn-primary w-full py-2.5" disabled={busy || !email || !password}>{busy ? 'Signing in…' : needsMfa ? 'Verify' : 'Sign in'}</button>
      </form>
    </AuthCard>
  );
}
