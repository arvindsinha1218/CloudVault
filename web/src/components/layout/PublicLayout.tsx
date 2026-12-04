import type { ReactNode } from 'react';
import { Link } from 'react-router-dom';
import { Logo } from '../common/Logo';

export function PublicHeader() {
  return (
    <header className="sticky top-0 z-30 border-b border-slate-200/70 bg-white/85 backdrop-blur">
      <div className="mx-auto flex h-16 max-w-6xl items-center justify-between px-4">
        <Logo />
        <nav className="flex items-center gap-1 text-sm">
          <Link to="/pricing" className="btn-ghost hidden sm:inline-flex">Pricing</Link>
          <Link to="/login" className="btn-ghost">Sign in</Link>
          <Link to="/register" className="btn-primary">Get started free</Link>
        </nav>
      </div>
    </header>
  );
}

export function PublicFooter() {
  return (
    <footer className="border-t border-slate-200 bg-white">
      <div className="mx-auto flex max-w-6xl flex-col gap-3 px-4 py-8 text-sm text-slate-500 sm:flex-row sm:items-center sm:justify-between">
        <p>© {new Date().getFullYear()} CloudVault. Data stored in India (OCI Mumbai).</p>
        <div className="flex gap-4">
          <Link to="/terms" className="hover:text-slate-800">Terms</Link>
          <Link to="/privacy" className="hover:text-slate-800">Privacy</Link>
          <a href="mailto:support@cloudvault.example" className="hover:text-slate-800">Support</a>
          {import.meta.env.DEV && <Link to="/dev/outbox" className="hover:text-slate-800">Dev mailbox</Link>}
        </div>
      </div>
    </footer>
  );
}

export function AuthCard({ title, subtitle, children }: { title: string; subtitle?: ReactNode; children: ReactNode }) {
  return (
    <div className="flex min-h-full flex-col bg-gradient-to-br from-navy-50 via-white to-teal-50">
      <div className="px-6 py-5"><Logo /></div>
      <div className="flex flex-1 items-start justify-center px-4 pb-16 pt-6 sm:items-center sm:pt-0">
        <div className="card w-full max-w-md p-7 sm:p-8">
          <h1 className="text-2xl font-semibold text-navy-900">{title}</h1>
          {subtitle && <p className="mt-1 text-sm text-slate-500">{subtitle}</p>}
          <div className="mt-6">{children}</div>
        </div>
      </div>
    </div>
  );
}
