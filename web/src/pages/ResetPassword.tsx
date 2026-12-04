import { useState } from 'react';
import { Link, useSearchParams } from 'react-router-dom';
import { AuthCard } from '../components/layout/PublicLayout';
import { api, errorMessage } from '../services/api';

export default function ResetPassword() {
  const [params] = useSearchParams();
  const token = params.get('token') ?? '';
  const [password, setPassword] = useState('');
  const [confirm, setConfirm] = useState('');
  const [done, setDone] = useState(false);
  const [error, setError] = useState<string | null>(null);
  return (
    <AuthCard title="Choose a new password">
      {done ? (
        <div className="space-y-4">
          <p className="rounded-lg bg-teal-50 px-3 py-2 text-sm text-teal-800">Password updated. All devices were signed out for your security.</p>
          <Link to="/login" className="btn-primary w-full">Sign in</Link>
        </div>
      ) : (
        <form className="space-y-4" onSubmit={async (e) => {
          e.preventDefault();
          if (password !== confirm) return setError("Passwords don't match");
          try {
            await api('/auth/reset-password', { method: 'POST', auth: false, body: { token, password } });
            setDone(true);
          } catch (err) {
            setError(errorMessage(err));
          }
        }}>
          {!token && <p className="text-sm text-red-600">This reset link is incomplete. Request a new one.</p>}
          {error && <p className="rounded-lg bg-red-50 px-3 py-2 text-sm text-red-700">{error}</p>}
          <div>
            <label className="label" htmlFor="pw">New password</label>
            <input id="pw" type="password" className="input" autoComplete="new-password" value={password} onChange={(e) => setPassword(e.target.value)} />
            <p className="mt-1 text-xs text-slate-500">At least 8 characters with letters and numbers.</p>
          </div>
          <div>
            <label className="label" htmlFor="pw2">Confirm password</label>
            <input id="pw2" type="password" className="input" autoComplete="new-password" value={confirm} onChange={(e) => setConfirm(e.target.value)} />
          </div>
          <button className="btn-primary w-full" disabled={!token || !password}>Update password</button>
        </form>
      )}
    </AuthCard>
  );
}
