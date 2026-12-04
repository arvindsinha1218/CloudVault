import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { AlertTriangle } from 'lucide-react';
import { api, ApiError, errorMessage } from '../services/api';
import type { Page, Payment, Plan, Subscription } from '../types';
import { PlanCard } from './PlanCard';
import { Loading } from '../components/common/Spinner';
import { StatusBadge } from '../components/common/Badges';
import { ConfirmDialog } from '../components/common/ConfirmDialog';
import { useUsage } from '../components/common/UsageMeter';
import { useAuth, isTenantAdmin } from '../store/auth';
import { toast } from '../store/ui';
import { formatBytes, formatDate, formatInr } from '../utils/format';
import { openRazorpay } from '../services/razorpay';

interface Current { subscription: Subscription | null; plan: Plan; members: number; gateway: string }
interface CheckoutResp { paymentId: string; gateway: string; checkoutPath?: string; keyId?: string; orderId: string; amountPaise: number; planName: string; scheduled?: boolean; effectiveAt?: string }

export default function Billing() {
  const tenant = useAuth((s) => s.tenant);
  const admin = isTenantAdmin(tenant);
  const navigate = useNavigate();
  const qc = useQueryClient();
  const { data: usage } = useUsage();
  const [pending, setPending] = useState<Plan | null>(null);
  const [confirmCancel, setConfirmCancel] = useState(false);
  const current = useQuery({ queryKey: ['subscription'], queryFn: () => api<Current>('/subscriptions/current') });
  const plans = useQuery({ queryKey: ['plans'], queryFn: () => api<Plan[]>('/plans') });
  const payments = useQuery({ queryKey: ['payments'], queryFn: () => api<Page<Payment>>('/payments') });

  const refreshAll = () => ['subscription', 'payments', 'usage', 'quota'].forEach((k) => void qc.invalidateQueries({ queryKey: [k] }));

  const checkout = useMutation({
    mutationFn: (plan: Plan) => api<CheckoutResp>('/subscriptions/checkout', { method: 'POST', body: { planCode: plan.code }, idempotencyKey: crypto.randomUUID() }),
    onSuccess: async (r) => {
      setPending(null);
      if (r.scheduled) {
        toast.success(`Your plan will switch to Free on ${formatDate(r.effectiveAt)}`);
        refreshAll();
      } else if (r.gateway === 'mock') {
        navigate(`/billing/checkout/${r.paymentId}`);
      } else if (r.gateway === 'razorpay' && r.keyId) {
        await openRazorpay(r.keyId, r.orderId, r.amountPaise, r.planName);
        toast.info('Payment submitted. Your plan activates as soon as Razorpay confirms it.');
        setTimeout(refreshAll, 3000);
      }
    },
    onError: (e) => toast.error(e instanceof ApiError && e.code.startsWith('DOWNGRADE_BLOCKED') ? e.message : errorMessage(e)),
  });
  const cancel = useMutation({
    mutationFn: (c: boolean) => api(c ? '/subscriptions/cancel' : '/subscriptions/resume', { method: 'POST' }),
    onSuccess: (_d, c) => { toast.success(c ? 'Renewal cancelled' : 'Renewal resumed'); setConfirmCancel(false); refreshAll(); },
    onError: (e) => toast.error(errorMessage(e)),
  });

  if (current.isLoading || plans.isLoading) return <Loading />;
  const sub = current.data?.subscription;
  const plan = current.data?.plan;
  const audiencePlans = (plans.data ?? []).filter((p) => p.code === 'FREE' || p.audience === (tenant?.type ?? 'PERSONAL'));
  const usedTotal = (usage?.usedBytes ?? 0) + (usage?.reservedBytes ?? 0);

  return (
    <div className="mx-auto max-w-6xl space-y-6 p-4 lg:p-6">
      <h1 className="page-title">Billing</h1>
      {!admin && <p className="rounded-lg bg-slate-100 px-4 py-2 text-sm text-slate-600">Only the workspace owner or an admin can change the plan.</p>}

      {sub && plan && (
        <div className="card p-6">
          <div className="flex flex-wrap items-start justify-between gap-4">
            <div>
              <p className="text-sm text-slate-500">Current plan</p>
              <p className="mt-1 flex items-center gap-2 text-2xl font-bold text-navy-900">{plan.name} <StatusBadge status={sub.status} /></p>
              <p className="mt-1 text-sm text-slate-600">
                {plan.pricePaise ? `${formatInr(plan.pricePaise)}/month (excl. GST)` : 'Free forever'} · {formatBytes(plan.storageLimitBytes, 0)} · {plan.maxUsers} user{plan.maxUsers > 1 ? 's' : ''}
              </p>
              {sub.currentPeriodEnd && (
                <p className="mt-1 text-sm text-slate-500">
                  {sub.cancelAtPeriodEnd ? `Ends on ${formatDate(sub.currentPeriodEnd)}, then moves to Free` : `Renews on ${formatDate(sub.currentPeriodEnd)}`}
                </p>
              )}
            </div>
            {admin && plan.pricePaise > 0 && (
              sub.cancelAtPeriodEnd
                ? <button className="btn-secondary" onClick={() => cancel.mutate(false)}>Resume renewal</button>
                : <button className="btn-secondary" onClick={() => setConfirmCancel(true)}>Cancel renewal</button>
            )}
          </div>
          {sub.status === 'GRACE_PERIOD' && (
            <Alert>Your renewal payment is overdue. Pay by {formatDate(sub.graceUntil)} to avoid paused uploads.
              {admin && <button className="btn-primary ml-3 py-1" onClick={() => checkout.mutate(plan)}>Pay now</button>}</Alert>
          )}
          {sub.status === 'RESTRICTED' && (
            <Alert>Uploads are paused because the grace period ended. Downloads and deletion still work.
              {admin && <button className="btn-primary ml-3 py-1" onClick={() => checkout.mutate(plan)}>Renew now</button>}</Alert>
          )}
        </div>
      )}

      <div>
        <h2 className="mb-4 text-lg font-semibold text-navy-900">Plans</h2>
        <div className="grid gap-5 sm:grid-cols-2 xl:grid-cols-3">
          {audiencePlans.map((p) => {
            const isCurrent = p.code === plan?.code;
            const tooSmall = usedTotal > p.storageLimitBytes || (current.data?.members ?? 1) > p.maxUsers;
            const businessOnly = p.audience === 'BUSINESS' && tenant?.type !== 'BUSINESS';
            return (
              <PlanCard key={p.code} plan={p} current={isCurrent} cta={
                p.customPricing ? <a href="mailto:sales@cloudvault.example" className="btn-secondary w-full">Contact sales</a>
                : isCurrent ? <button className="btn-secondary w-full" disabled>Current plan</button>
                : !admin || businessOnly ? null
                : <button className={p.pricePaise > (plan?.pricePaise ?? 0) ? 'btn-primary w-full' : 'btn-secondary w-full'}
                    disabled={tooSmall || checkout.isPending} title={tooSmall ? 'Your current usage or member count exceeds this plan' : undefined}
                    onClick={() => setPending(p)}>
                    {tooSmall ? 'Over plan limits' : p.pricePaise > (plan?.pricePaise ?? 0) ? 'Upgrade' : 'Switch'}
                  </button>
              } />
            );
          })}
        </div>
      </div>

      <div className="card">
        <h2 className="border-b border-slate-200 px-6 py-4 font-semibold text-navy-900">Payment history</h2>
        {!payments.data?.items.length ? <p className="px-6 py-6 text-sm text-slate-500">No payments yet.</p> : (
          <div className="overflow-x-auto">
            <table className="w-full min-w-[640px]">
              <thead className="border-b border-slate-200"><tr><th className="table-th">Date</th><th className="table-th">Plan</th><th className="table-th">Amount</th><th className="table-th">Status</th><th className="table-th">Invoice</th></tr></thead>
              <tbody className="divide-y divide-slate-100">
                {payments.data.items.map((p) => (
                  <tr key={p.id}>
                    <td className="table-td text-slate-600">{formatDate(p.paidAt ?? p.createdAt)}</td>
                    <td className="table-td">{p.planName}</td>
                    <td className="table-td">{formatInr(p.amountPaise)}</td>
                    <td className="table-td"><StatusBadge status={p.status} /></td>
                    <td className="table-td">{p.status === 'PAID' ? <Link className="text-teal-700 hover:underline" to={`/billing/invoice/${p.id}`}>{p.invoiceNumber}</Link> : '—'}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </div>

      <ConfirmDialog open={!!pending} title={`Switch to ${pending?.name}?`} busy={checkout.isPending}
        confirmLabel={pending?.pricePaise ? `Continue to payment (${formatInr(pending.pricePaise)})` : 'Schedule downgrade'}
        message={pending && (pending.pricePaise < (plan?.pricePaise ?? 0)
          ? <>Downgrading never deletes files. Your new limits: {formatBytes(pending.storageLimitBytes, 0)}, {pending.maxUsers} user(s), {pending.trashDays}-day trash. {pending.pricePaise === 0 && 'The change takes effect at the end of your current billing period.'}</>
          : <>You'll be charged {formatInr(pending.pricePaise)} + GST for one month. The new plan activates once the payment is confirmed.</>)}
        onConfirm={() => pending && checkout.mutate(pending)} onClose={() => setPending(null)} />
      <ConfirmDialog open={confirmCancel} danger title="Cancel renewal?" confirmLabel="Cancel renewal" busy={cancel.isPending}
        message={`You keep ${plan?.name} until ${formatDate(sub?.currentPeriodEnd)}. After that the workspace moves to Free. Files are never deleted, but uploads pause if you're over the Free limit.`}
        onConfirm={() => cancel.mutate(true)} onClose={() => setConfirmCancel(false)} />
    </div>
  );
}

function Alert({ children }: { children: React.ReactNode }) {
  return <div className="mt-4 flex flex-wrap items-center gap-2 rounded-lg border border-amber-200 bg-amber-50 px-4 py-2.5 text-sm text-amber-900"><AlertTriangle className="h-4 w-4" /> {children}</div>;
}
