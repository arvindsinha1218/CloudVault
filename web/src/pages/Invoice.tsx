import { useParams } from 'react-router-dom';
import { useQuery } from '@tanstack/react-query';
import { Printer } from 'lucide-react';
import { api, errorMessage } from '../services/api';
import { Loading } from '../components/common/Spinner';
import { formatDate, formatInr } from '../utils/format';

interface Inv { invoiceNumber: string; issuedAt: string; billedTo: string; description: string; amountPaise: number; currency: string; gateway: string; gatewayPaymentId: string | null; note: string }

export default function Invoice() {
  const { paymentId } = useParams();
  const { data, isLoading, error } = useQuery({ queryKey: ['invoice', paymentId], queryFn: () => api<Inv>(`/payments/${paymentId}/invoice`) });
  if (isLoading) return <Loading />;
  if (error || !data) return <p className="p-6 text-sm text-red-600">{errorMessage(error)}</p>;
  return (
    <div className="mx-auto max-w-2xl p-4 lg:p-6">
      <div className="mb-4 flex justify-end print:hidden"><button className="btn-secondary" onClick={() => window.print()}><Printer className="h-4 w-4" /> Print / Save PDF</button></div>
      <div className="card p-8">
        <div className="flex justify-between">
          <div><img src="/favicon.svg" alt="" className="h-10 w-10" /><p className="mt-2 font-semibold text-navy-900">CloudVault</p></div>
          <div className="text-right text-sm"><p className="text-lg font-semibold text-navy-900">Payment receipt</p><p className="text-slate-500">{data.invoiceNumber}</p><p className="text-slate-500">{formatDate(data.issuedAt)}</p></div>
        </div>
        <div className="mt-8 text-sm"><p className="text-slate-500">Billed to</p><p className="font-medium">{data.billedTo}</p></div>
        <table className="mt-6 w-full text-sm">
          <thead className="border-b border-slate-200"><tr><th className="py-2 text-left font-medium text-slate-500">Description</th><th className="py-2 text-right font-medium text-slate-500">Amount</th></tr></thead>
          <tbody><tr className="border-b border-slate-100"><td className="py-3">{data.description}</td><td className="py-3 text-right">{formatInr(data.amountPaise)}</td></tr></tbody>
          <tfoot><tr><td className="py-3 text-right font-semibold">Total paid</td><td className="py-3 text-right font-semibold">{formatInr(data.amountPaise)}</td></tr></tfoot>
        </table>
        <p className="mt-6 text-xs text-slate-500">Paid via {data.gateway}{data.gatewayPaymentId ? ` · ${data.gatewayPaymentId}` : ''}</p>
        <p className="mt-1 text-xs text-slate-500">{data.note}</p>
      </div>
    </div>
  );
}
