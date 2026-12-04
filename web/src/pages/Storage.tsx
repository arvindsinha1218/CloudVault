import { Link } from 'react-router-dom';
import { useQuery } from '@tanstack/react-query';
import { api } from '../services/api';
import { useUsage, UsageBar } from '../components/common/UsageMeter';
import { Loading } from '../components/common/Spinner';
import type { Page } from '../types';
import { formatBytes, formatDate } from '../utils/format';

interface Ledger { id: string; eventType: string; deltaBytes: number; createdAt: string }

const ledgerLabels: Record<string, string> = {
  RESERVE: 'Space reserved for upload', COMMIT: 'Upload completed', RELEASE_ABORTED: 'Upload cancelled — reservation released',
  RELEASE_EXPIRED: 'Upload expired — reservation released', PURGE: 'Deleted forever', VERSION_EXPIRED: 'Old version expired',
  RECONCILE: 'Usage reconciliation adjustment',
};

export default function Storage() {
  const { data: usage, isLoading } = useUsage();
  const ledger = useQuery({ queryKey: ['ledger'], queryFn: () => api<Page<Ledger>>('/storage/ledger?size=15') });
  if (isLoading || !usage) return <Loading />;
  const stats = [
    ['Used', usage.usedBytes, 'bg-teal-500'],
    ['Reserved', usage.reservedBytes, 'bg-sky-400'],
    ['Available', usage.availableBytes, 'bg-slate-200'],
  ] as const;
  const maxCat = Math.max(1, ...usage.breakdown.map((b) => b.bytes));
  const dlPct = usage.monthlyDownloadBytes ? (usage.downloadedBytesThisMonth / usage.monthlyDownloadBytes) * 100 : 0;
  return (
    <div className="mx-auto max-w-5xl space-y-6 p-4 lg:p-6">
      <h1 className="page-title">Storage</h1>
      <div className="card p-6">
        <div className="flex flex-wrap items-end justify-between gap-4">
          <div>
            <p className="text-sm text-slate-500">{usage.planName} plan</p>
            <p className="mt-1 text-3xl font-bold text-navy-900">{formatBytes(usage.usedBytes)} <span className="text-base font-medium text-slate-500">of {formatBytes(usage.quotaBytes)}</span></p>
          </div>
          <Link to="/billing" className="btn-primary">Upgrade storage</Link>
        </div>
        <div className="mt-5"><UsageBar usage={usage} tall /></div>
        <div className="mt-4 grid gap-4 sm:grid-cols-3">
          {stats.map(([label, bytes, color]) => (
            <div key={label} className="flex items-center gap-3">
              <span className={`h-3 w-3 rounded-full ${color}`} />
              <div>
                <p className="text-xs text-slate-500">{label}</p>
                <p className="font-semibold text-slate-800">{formatBytes(bytes)}</p>
              </div>
            </div>
          ))}
        </div>
        <p className="mt-4 text-xs text-slate-500">
          Available = plan quota − used − reserved. Reserved space belongs to uploads in progress. Trash and older versions count toward used space.
        </p>
        {usage.usagePercentage >= 90 && (
          <p className="mt-3 rounded-lg bg-amber-50 px-3 py-2 text-sm text-amber-800">You've used {usage.usagePercentage}% of your storage. Free up space or upgrade to keep uploading.</p>
        )}
      </div>

      <div className="grid gap-6 md:grid-cols-2">
        <div className="card p-6">
          <h2 className="mb-4 font-semibold text-navy-900">What's using space</h2>
          {!usage.breakdown.length ? <p className="text-sm text-slate-500">Nothing stored yet.</p> : (
            <ul className="space-y-3">
              {usage.breakdown.sort((a, b) => b.bytes - a.bytes).map((b) => (
                <li key={b.category}>
                  <div className="mb-1 flex justify-between text-sm">
                    <span className="font-medium text-slate-700">{b.category} <span className="font-normal text-slate-400">· {b.count}</span></span>
                    <span className="text-slate-600">{formatBytes(b.bytes)}</span>
                  </div>
                  <div className="h-2 rounded-full bg-slate-100"><div className="h-full rounded-full bg-teal-500" style={{ width: `${(b.bytes / maxCat) * 100}%` }} /></div>
                </li>
              ))}
            </ul>
          )}
        </div>
        <div className="card p-6">
          <h2 className="mb-4 font-semibold text-navy-900">This month</h2>
          <dl className="space-y-3 text-sm">
            <div className="flex justify-between"><dt className="text-slate-500">Files</dt><dd className="font-medium">{usage.fileCount.toLocaleString('en-IN')}</dd></div>
            <div>
              <div className="flex justify-between"><dt className="text-slate-500">Downloads</dt><dd className="font-medium">{formatBytes(usage.downloadedBytesThisMonth)} of {formatBytes(usage.monthlyDownloadBytes)}</dd></div>
              <div className="mt-2 h-2 rounded-full bg-slate-100"><div className="h-full rounded-full bg-indigo-500" style={{ width: `${Math.min(100, dlPct)}%` }} /></div>
              <p className="mt-1 text-xs text-slate-500">Fair-use download allowance, including share-link downloads.</p>
            </div>
          </dl>
        </div>
      </div>

      <div className="card">
        <h2 className="border-b border-slate-200 px-6 py-4 font-semibold text-navy-900">Usage history</h2>
        <ul className="divide-y divide-slate-100">
          {ledger.data?.items.map((l) => (
            <li key={l.id} className="flex items-center justify-between px-6 py-2.5 text-sm">
              <span className="text-slate-700">{ledgerLabels[l.eventType] ?? l.eventType}</span>
              <span className="flex gap-6">
                <span className={l.deltaBytes < 0 ? 'text-emerald-600' : 'text-slate-700'}>{l.deltaBytes < 0 ? '−' : '+'}{formatBytes(Math.abs(l.deltaBytes))}</span>
                <span className="w-28 text-right text-slate-400">{formatDate(l.createdAt)}</span>
              </span>
            </li>
          ))}
          {ledger.data && !ledger.data.items.length && <li className="px-6 py-6 text-center text-sm text-slate-500">No activity yet</li>}
        </ul>
      </div>
    </div>
  );
}
