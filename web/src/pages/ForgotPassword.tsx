import { useState } from 'react';
import { Link } from 'react-router-dom';
import { AuthCard } from '../components/layout/PublicLayout';
import { api, errorMessage } from '../services/api';

export default function ForgotPassword() {
  const [email, setEmail] = useState('');
  const [sent, setSent] = useState(false);
  const [error, setError] = useState<string | null>(null);
  return (
    <AuthCard title="Reset your password" subtitle="We'll email you a link to set a new password.">
      {sent ? (
        <div className="space-y-4">
          <p className="rounded-lg bg-teal-50 px-3 py-2 text-sm text-teal-800">If an account exists for {email}, a reset link is on its way. It expires in 1 hour.</p>
          {import.meta.env.DEV && <p className="text-xs text-slate-500">Dev mode: open the <Link to="/dev/outbox" className="underline">dev mailbox</Link> to see the email.</p>}
          <Link to="/login" className="btn-secondary w-full">Back to sign in</Link>
        </div>
      ) : (
        <form className="space-y-4" onSubmit={async (e) => {
          e.preventDefault();
          try {
            await api('/auth/forgot-password', { method: 'POST', auth: false, body: { email } });
            setSent(true);
          } catch (err) {
            setError(errorMessage(err));
          }
        }}>
          {error && <p className="text-sm text-red-600">{error}</p>}
          <div>
            <label className="label" htmlFor="email">Email</label>
            <input id="email" type="email" className="input" value={email} onChange={(e) => setEmail(e.target.value)} required autoComplete="email" />
          </div>
          <button className="btn-primary w-full" disabled={!email}>Send reset link</button>
          <Link to="/login" className="block text-center text-sm text-teal-700 hover:underline">Back to sign in</Link>
        </form>
      )}
    </AuthCard>
  );
}
