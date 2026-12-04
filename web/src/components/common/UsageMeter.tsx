import { useQuery } from '@tanstack/react-query';
import { Link } from 'react-router-dom';
import { api } from '../../services/api';
import type { Usage } from '../../types';
import { formatBytes, cx } from '../../utils/format';

export function useUsage() {
  return useQuery({ queryKey: ['usage'], queryFn: () => api<Usage>('/storage/usage') });
}

/** Shows used, reserved and available storage consistently (blueprint UX requirement). */
export function UsageBar({ usage, tall }: { usage: Usage; tall?: boolean }) {
  const pct = (n: number) => (usage.quotaBytes ? Math.min(100, (n / usage.quotaBytes) * 100) : 0);
  const used = pct(usage.usedBytes);
  const reserved = pct(usage.reservedBytes);
  const color = usage.usagePercentage >= 95 ? 'bg-red-500' : usage.usagePercentage >= 80 ? 'bg-amber-500' : 'bg-teal-500';
  return (
    <div
      className={cx('flex w-full overflow-hidden rounded-full bg-slate-200', tall ? 'h-3' : 'h-1.5')}
      role="meter"
      aria-valuemin={0}
      aria-valuemax={100}
      aria-valuenow={usage.usagePercentage}
      aria-label="Storage used"
    >
      <div className={color} style={{ width: `${used}%` }} />
      <div className="bg-sky-400" style={{ width: `${reserved}%` }} title="Reserved for uploads in progress" />
    </div>
  );
}

export function SidebarUsage() {
  const { data } = useUsage();
  if (!data) return null;
  return (
    <Link to="/storage" className="block rounded-xl px-3 py-3 hover:bg-slate-100">
      <div className="mb-2 flex items-center justify-between text-xs">
        <span className="font-medium text-slate-700">Storage</span>
        <span className="text-slate-500">{data.planName}</span>
      </div>
      <UsageBar usage={data} />
      <p className="mt-2 text-xs text-slate-500">
        {formatBytes(data.usedBytes)} of {formatBytes(data.quotaBytes)} used
        {data.reservedBytes > 0 && <> · {formatBytes(data.reservedBytes)} reserved</>}
      </p>
      {data.uploadsRestricted && <p className="mt-1 text-xs font-medium text-red-600">Uploads paused — renew plan</p>}
    </Link>
  );
}
