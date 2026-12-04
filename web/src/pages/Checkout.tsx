import { useEffect, useState } from 'react';
import { useNavigate, useParams } from 'react-router-dom';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { FlaskConical } from 'lucide-react';
import { api, errorMessage } from '../services/api';
import { Loading } from '../components/common/Spinner';
import { toast } from '../store/ui';
import { formatInr } from '../utils/format';

interface Info { paymentId: string; status: string; planName: string; amountPaise: number; orderId: string }

/** Test checkout for the dev "mock" gateway. Payment results arrive as signed webhooks, like a real gateway. */
export default function Checkout() {
  const { paymentId } = useParams();
  const navigate = useNavigate();
  const qc = useQueryClient();
  const [busy, setBusy] = useState(false);
  const { data, isLoading, error, refetch } = useQuery({ queryKey: ['mock-payment', paymentId], queryFn: () => api<Info>(`/payments/mock/${paymentId}`) });
  useEffect(() => {
    if (data?.status === 'PAID') {
      ['subscription', 'payments', 'usage', 'quota', 'tenants'].forEach((k) => void qc.invalidateQueries({ queryKey: [k] }));
    }
  }, [data?.status, qc]);
  const simulate = async (outcome: 'success' | 'failure') => {
    setBusy(true);
    try {
      await api(`/payments/mock/${paymentId}/simulate`, { method: 'POST', body: { outcome } });
      await refetch();
      if (outcome === 'success') {
        toast.success('Payment confirmed: plan activated');
        navigate('/billing');
      } else toast.error('Payment failed (simulated)');
    } catch (e) {
      toast.error(errorMessage(e));
    } finally {
      setBusy(false);
    }
  };
  if (isLoading) return <Loading />;
  if (error || !data) return <p className="p-6 text-sm text-red-600">{errorMessage(error)}</p>;
  return (
    <div className="mx-auto max-w-md p-6">
      <div className="card p-6">
        <div className="mb-4 flex items-center gap-2 rounded-lg bg-amber-50 px-3 py-2 text-xs text-amber-800">
          <FlaskConical className="h-4 w-4" /> Test checkout. No real money moves. Configure Razorpay for live payments.
        </div>
        <p className="text-sm text-slate-500">CloudVault {data.planName} · 1 month</p>
        <p className="mt-1 text-3xl font-bold text-navy-900">{formatInr(data.amountPaise)} <span className="text-sm font-normal text-slate-500">+ GST</span></p>
        <p className="mt-1 font-mono text-xs text-slate-400">Order {data.orderId}</p>
        {data.status === 'PAID' ? (
          <p className="mt-6 rounded-lg bg-emerald-50 px-3 py-2 text-sm text-emerald-800">This payment is complete.</p>
        ) : (
          <div className="mt-6 space-y-2">
            <button className="btn-primary w-full py-2.5" disabled={busy} onClick={() => simulate('success')}>Pay {formatInr(data.amountPaise)} (test)</button>
            <button className="btn-secondary w-full" disabled={busy} onClick={() => simulate('failure')}>Simulate failed payment</button>
            <button className="btn-ghost w-full" onClick={() => navigate('/billing')}>Cancel</button>
          </div>
        )}
      </div>
    </div>
  );
}
