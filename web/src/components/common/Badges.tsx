import { ShieldAlert, ShieldQuestion } from 'lucide-react';
import type { ScanStatus } from '../../types';
import { cx } from '../../utils/format';

export function ScanBadge({ status }: { status: ScanStatus }) {
  if (status === 'CLEAN') return null;
  if (status === 'QUARANTINED')
    return (
      <span className="badge bg-red-100 text-red-700" title="Blocked by the security scan">
        <ShieldAlert className="h-3 w-3" /> Blocked
      </span>
    );
  return (
    <span className="badge bg-sky-100 text-sky-700" title="Security scan in progress — available shortly">
      <ShieldQuestion className="h-3 w-3" /> Scanning
    </span>
  );
}

const tone: Record<string, string> = {
  ACTIVE: 'bg-emerald-100 text-emerald-700', PAID: 'bg-emerald-100 text-emerald-700', CLEAN: 'bg-emerald-100 text-emerald-700',
  RESOLVED: 'bg-emerald-100 text-emerald-700', PENDING: 'bg-sky-100 text-sky-700', OPEN: 'bg-sky-100 text-sky-700',
  IN_PROGRESS: 'bg-indigo-100 text-indigo-700', GRACE_PERIOD: 'bg-amber-100 text-amber-800', EXHAUSTED: 'bg-amber-100 text-amber-800',
  EXPIRED: 'bg-slate-200 text-slate-600', REVOKED: 'bg-slate-200 text-slate-600', ENDED: 'bg-slate-200 text-slate-600',
  FAILED: 'bg-red-100 text-red-700', RESTRICTED: 'bg-red-100 text-red-700', SUSPENDED: 'bg-red-100 text-red-700',
  QUARANTINED: 'bg-red-100 text-red-700',
};

export function StatusBadge({ status, label }: { status: string; label?: string }) {
  return <span className={cx('badge', tone[status] ?? 'bg-slate-100 text-slate-600')}>{label ?? status.replace(/_/g, ' ').toLowerCase()}</span>;
}
