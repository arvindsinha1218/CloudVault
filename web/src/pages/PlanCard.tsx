import type { ReactNode } from 'react';
import { Check, X } from 'lucide-react';
import type { Plan } from '../types';
import { formatBytes, formatInr, cx } from '../utils/format';

export function planFeatures(p: Plan): [string, boolean][] {
  return [
    [`${p.maxUsers > 1 ? `Up to ${p.maxUsers} users` : '1 user'}`, true],
    [`Files up to ${formatBytes(p.maxFileBytes)}`, true],
    [`${p.versionDays}-day version history`, true],
    [`${p.trashDays}-day recycle bin`, true],
    [`${p.maxShareLinks.toLocaleString('en-IN')} active share links`, true],
    ['Password-protected links', p.passwordLinks],
    ['Team folders', p.teamFolders],
    [p.auditLogs === 'ADVANCED' ? 'Advanced audit logs' : 'Audit logs', p.auditLogs !== 'NONE'],
    ['Priority support', p.prioritySupport],
  ];
}

export function PlanCard({ plan, cta, highlight, current }: { plan: Plan; cta?: ReactNode; highlight?: boolean; current?: boolean }) {
  return (
    <div className={cx('card relative flex flex-col p-6', highlight && 'ring-2 ring-teal-500', current && 'ring-2 ring-navy-900')}>
      {highlight && !current && <span className="badge absolute -top-2.5 left-6 bg-teal-600 text-white">Most popular</span>}
      {current && <span className="badge absolute -top-2.5 left-6 bg-navy-900 text-white">Current plan</span>}
      <h3 className="font-semibold text-navy-900">{plan.name}</h3>
      <p className="mt-3">
        {plan.customPricing ? (
          <span className="text-2xl font-bold text-navy-900">Custom</span>
        ) : (
          <>
            <span className="text-3xl font-bold text-navy-900">{formatInr(plan.pricePaise)}</span>
            <span className="text-sm text-slate-500"> /month</span>
          </>
        )}
      </p>
      <p className="mt-1 text-sm font-medium text-teal-700">{plan.customPricing ? 'Tailored storage' : `${formatBytes(plan.storageLimitBytes, 0)} storage`}</p>
      <ul className="mt-5 flex-1 space-y-2 text-sm">
        {planFeatures(plan).map(([label, on]) => (
          <li key={label} className={cx('flex gap-2', on ? 'text-slate-700' : 'text-slate-400')}>
            {on ? <Check className="mt-0.5 h-4 w-4 shrink-0 text-teal-600" /> : <X className="mt-0.5 h-4 w-4 shrink-0" />} {label}
          </li>
        ))}
      </ul>
      {cta && <div className="mt-6">{cta}</div>}
    </div>
  );
}
