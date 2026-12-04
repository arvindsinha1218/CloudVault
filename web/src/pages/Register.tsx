import { useState } from 'react';
import { Link, useNavigate, useSearchParams } from 'react-router-dom';
import { z } from 'zod';
import { Building2, User } from 'lucide-react';
import { AuthCard } from '../components/layout/PublicLayout';
import { api, errorMessage } from '../services/api';
import { useAuth } from '../store/auth';
import type { AuthResponse } from '../types';
import { cx } from '../utils/format';

const schema = z.object({
  fullName: z.string().trim().min(1, 'Enter your name').max(200),
  email: z.string().trim().email('Enter a valid email'),
  password: z.string().regex(/^(?=.*[A-Za-z])(?=.*\d).{8,128}$/, 'Use at least 8 characters with letters and numbers'),
  accountType: z.enum(['PERSONAL', 'BUSINESS']),
  organizationName: z.string().trim().max(200).optional(),
  accept: z.literal(true, { errorMap: () => ({ message: 'Please accept the Terms and Privacy Policy' }) }),
}).refine((v) => v.accountType === 'PERSONAL' || !!v.organizationName, { message: 'Enter your organisation name', path: ['organizationName'] });

export default function Register() {
  const [params] = useSearchParams();
  const navigate = useNavigate();
  const setSession = useAuth((s) => s.setSession);
  const [form, setForm] = useState({
    fullName: '', email: '', password: '', organizationName: '',
    accountType: (params.get('type') === 'business' ? 'BUSINESS' : 'PERSONAL') as 'PERSONAL' | 'BUSINESS', accept: false,
  });
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [busy, setBusy] = useState(false);
  const set = (k: keyof typeof form, v: string | boolean) => setForm((f) => ({ ...f, [k]: v }));

  const submit = async (e: React.FormEvent) => {
    e.preventDefault();
    const parsed = schema.safeParse({ ...form, organizationName: form.organizationName || undefined });
    if (!parsed.success) {
      setErrors(Object.fromEntries(parsed.error.issues.map((i) => [i.path[0], i.message])));
      return;
    }
    setErrors({});
    setBusy(true);
    try {
      const { accept: _accept, ...body } = parsed.data;
      void _accept;
      const r = await api<AuthResponse>('/auth/register', { method: 'POST', auth: false, body });
      setSession(r);
      navigate('/drive', { replace: true });
    } catch (err) {
      setErrors({ form: errorMessage(err) });
    } finally {
      setBusy(false);
    }
  };

  const field = (k: 'fullName' | 'email' | 'password' | 'organizationName', label: string, type = 'text', auto?: string) => (
    <div>
      <label className="label" htmlFor={k}>{label}</label>
      <input id={k} type={type} autoComplete={auto} className={cx('input', errors[k] && 'border-red-400')} value={form[k]}
        onChange={(e) => set(k, e.target.value)} aria-invalid={!!errors[k]} aria-describedby={errors[k] ? `${k}-err` : undefined} />
      {errors[k] && <p id={`${k}-err`} className="mt-1 text-xs text-red-600">{errors[k]}</p>}
    </div>
  );

  return (
    <AuthCard title="Create your account" subtitle={<>Already have one? <Link to="/login" className="font-medium text-teal-700 hover:underline">Sign in</Link></>}>
      <form onSubmit={submit} className="space-y-4" noValidate>
        {errors.form && <p className="rounded-lg bg-red-50 px-3 py-2 text-sm text-red-700" role="alert">{errors.form}</p>}
        <div className="grid grid-cols-2 gap-2" role="radiogroup" aria-label="Account type">
          {([['PERSONAL', 'Personal', User], ['BUSINESS', 'Business', Building2]] as const).map(([v, label, Icon]) => (
            <button type="button" key={v} role="radio" aria-checked={form.accountType === v} onClick={() => set('accountType', v)}
              className={cx('flex items-center justify-center gap-2 rounded-lg border px-3 py-2.5 text-sm font-medium',
                form.accountType === v ? 'border-teal-500 bg-teal-50 text-teal-800' : 'border-slate-300 text-slate-600 hover:bg-slate-50')}>
              <Icon className="h-4 w-4" /> {label}
            </button>
          ))}
        </div>
        {form.accountType === 'BUSINESS' && field('organizationName', 'Organisation name', 'text', 'organization')}
        {field('fullName', 'Your name', 'text', 'name')}
        {field('email', 'Email', 'email', 'email')}
        {field('password', 'Password', 'password', 'new-password')}
        <div>
          <label className="flex items-start gap-2 text-sm text-slate-600">
            <input type="checkbox" className="mt-0.5 h-4 w-4 rounded border-slate-300 text-teal-600" checked={form.accept} onChange={(e) => set('accept', e.target.checked)} />
            <span>I agree to the <Link to="/terms" className="text-teal-700 underline" target="_blank">Terms of Service</Link> and <Link to="/privacy" className="text-teal-700 underline" target="_blank">Privacy Policy</Link>.</span>
          </label>
          {errors.accept && <p className="mt-1 text-xs text-red-600">{errors.accept}</p>}
        </div>
        <button className="btn-primary w-full py-2.5" disabled={busy}>{busy ? 'Creating account…' : 'Create account'}</button>
        <p className="text-center text-xs text-slate-500">Starts on the Free plan (5 GB). Upgrade any time.</p>
      </form>
    </AuthCard>
  );
}
