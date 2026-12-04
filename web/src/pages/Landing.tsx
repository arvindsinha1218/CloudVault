import { useEffect } from 'react';
import { Link } from 'react-router-dom';
import { useQuery } from '@tanstack/react-query';
import { Check, Clock3, FolderLock, History, Link2, ShieldCheck, Users, Building2, Gauge } from 'lucide-react';
import { PublicFooter, PublicHeader } from '../components/layout/PublicLayout';
import { PlanCard } from './PlanCard';
import { api } from '../services/api';
import type { Plan } from '../types';

const features = [
  { icon: ShieldCheck, title: 'Private by default', text: 'Private buckets, short-lived access links and a security scan on every upload.' },
  { icon: Link2, title: 'Safe sharing', text: 'Expiring links, optional passwords, download limits and instant revocation.' },
  { icon: Users, title: 'Business workspaces', text: 'Invite your team, assign roles and keep a full audit trail of access.' },
  { icon: History, title: 'Version history', text: 'Re-upload a file to keep earlier versions. Restore any of them in one click.' },
  { icon: Gauge, title: 'Clear storage limits', text: 'See exactly what you use, what is reserved and what is left. No surprises.' },
  { icon: Clock3, title: 'Recycle bin', text: 'Deleted something by mistake? Restore it from Trash within your plan\'s retention.' },
];

export default function Landing({ scrollTo }: { scrollTo?: string }) {
  const { data: plans } = useQuery({ queryKey: ['plans'], queryFn: () => api<Plan[]>('/plans', { auth: false }) });
  useEffect(() => {
    if (scrollTo) setTimeout(() => document.getElementById(scrollTo)?.scrollIntoView({ behavior: 'smooth' }), 50);
  }, [scrollTo]);
  return (
    <div className="min-h-full bg-white">
      <PublicHeader />
      <section className="relative overflow-hidden bg-gradient-to-b from-navy-900 to-navy-800 text-white">
        <div className="mx-auto grid max-w-6xl items-center gap-10 px-4 py-20 md:grid-cols-2 md:py-28">
          <div>
            <span className="badge bg-teal-500/15 text-teal-300 ring-1 ring-teal-400/30">Secure cloud storage for India</span>
            <h1 className="mt-4 text-4xl font-bold leading-tight tracking-tight md:text-5xl">
              Store, share and manage files <span className="text-teal-400">without the worry.</span>
            </h1>
            <p className="mt-5 max-w-lg text-lg text-slate-300">
              CloudVault keeps personal files and business documents organised, protected and easy to share, with plans that fit families, professionals and teams.
            </p>
            <div className="mt-8 flex flex-wrap gap-3">
              <Link to="/register" className="btn-primary px-5 py-2.5 text-base">Start free with 5 GB</Link>
              <Link to="/register?type=business" className="btn px-5 py-2.5 text-base bg-white/10 text-white hover:bg-white/20">
                <Building2 className="h-4 w-4" /> For business
              </Link>
            </div>
            <p className="mt-4 text-sm text-slate-400">No card required · Data stored in India</p>
          </div>
          <div className="hidden md:block">
            <div className="rounded-2xl bg-white/5 p-5 ring-1 ring-white/10 backdrop-blur">
              <div className="rounded-xl bg-white p-4 text-slate-800 shadow-2xl">
                <div className="mb-3 flex items-center gap-2 text-sm font-semibold text-navy-900"><FolderLock className="h-4 w-4 text-teal-600" /> Client Documents</div>
                {['GST Returns FY26.pdf', 'Engagement Letter.docx', 'Balance Sheet.xlsx', 'KYC — Director.jpg'].map((n, i) => (
                  <div key={n} className="flex items-center justify-between border-t border-slate-100 py-2.5 text-sm">
                    <span>{n}</span>
                    <span className="text-xs text-slate-400">{['2.1 MB', '84 KB', '412 KB', '1.3 MB'][i]}</span>
                  </div>
                ))}
                <div className="mt-3 h-1.5 rounded-full bg-slate-100"><div className="h-full w-1/3 rounded-full bg-teal-500" /></div>
                <p className="mt-1.5 text-xs text-slate-500">32 GB of 100 GB used</p>
              </div>
            </div>
          </div>
        </div>
      </section>

      <section className="mx-auto max-w-6xl px-4 py-20">
        <h2 className="text-center text-3xl font-bold text-navy-900">Everything you need, nothing you don't</h2>
        <p className="mx-auto mt-3 max-w-2xl text-center text-slate-500">A focused, dependable drive for documents that matter, from family records to client files.</p>
        <div className="mt-12 grid gap-6 sm:grid-cols-2 lg:grid-cols-3">
          {features.map(({ icon: Icon, title, text }) => (
            <div key={title} className="card p-6">
              <div className="mb-4 inline-flex rounded-xl bg-teal-50 p-2.5 text-teal-600"><Icon className="h-5 w-5" /></div>
              <h3 className="font-semibold text-navy-900">{title}</h3>
              <p className="mt-1.5 text-sm text-slate-500">{text}</p>
            </div>
          ))}
        </div>
      </section>

      <section id="pricing" className="border-t border-slate-200 bg-slate-50 py-20">
        <div className="mx-auto max-w-6xl px-4">
          <h2 className="text-center text-3xl font-bold text-navy-900">Simple, transparent pricing</h2>
          <p className="mt-3 text-center text-slate-500">Prices in INR per month, excluding GST. Upgrade, downgrade or cancel any time.</p>
          <h3 className="mb-4 mt-12 text-sm font-semibold uppercase tracking-wider text-slate-500">Personal & family</h3>
          <div className="grid gap-5 sm:grid-cols-2 lg:grid-cols-4">
            {plans?.filter((p) => p.audience === 'PERSONAL').map((p) => <PlanCard key={p.code} plan={p} highlight={p.code === 'PERSONAL_PLUS'} cta={<Link to="/register" className={p.code === 'PERSONAL_PLUS' ? 'btn-primary w-full' : 'btn-secondary w-full'}>{p.pricePaise ? 'Get started' : 'Start free'}</Link>} />)}
          </div>
          <h3 className="mb-4 mt-12 text-sm font-semibold uppercase tracking-wider text-slate-500">Business</h3>
          <div className="grid gap-5 sm:grid-cols-2 lg:grid-cols-4">
            {plans?.filter((p) => p.audience === 'BUSINESS').map((p) => <PlanCard key={p.code} plan={p} highlight={p.code === 'BUSINESS_PRO'} cta={p.customPricing
              ? <a href="mailto:sales@cloudvault.example" className="btn-secondary w-full">Contact sales</a>
              : <Link to="/register?type=business" className={p.code === 'BUSINESS_PRO' ? 'btn-primary w-full' : 'btn-secondary w-full'}>Start business</Link>} />)}
          </div>
          <ul className="mx-auto mt-10 grid max-w-3xl gap-2 text-sm text-slate-600 sm:grid-cols-2">
            {['Retained versions and Trash count toward storage', 'Fair-use monthly download allowance on every plan', 'Your files are never deleted when you downgrade', 'Cancel any time; access continues to period end'].map((t) => (
              <li key={t} className="flex gap-2"><Check className="mt-0.5 h-4 w-4 shrink-0 text-teal-600" /> {t}</li>
            ))}
          </ul>
        </div>
      </section>
      <PublicFooter />
    </div>
  );
}
