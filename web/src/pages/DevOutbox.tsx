import { useQuery } from '@tanstack/react-query';
import { api, errorMessage } from '../services/api';
import { PublicHeader } from '../components/layout/PublicLayout';
import { formatDate } from '../utils/format';

interface Mail { id: string; channel: string; recipient: string; subject: string; body: string; createdAt: string }

/** Development only: shows emails the API "sent" (password resets, invitations, receipts). */
export default function DevOutbox() {
  const { data, error } = useQuery({ queryKey: ['outbox'], queryFn: () => api<Mail[]>('/dev/outbox', { auth: false }), refetchInterval: 3000 });
  return (
    <div className="min-h-screen bg-slate-50">
      <PublicHeader />
      <main className="mx-auto max-w-3xl px-4 py-8">
        <h1 className="page-title">Dev outbox</h1>
        <p className="mb-5 mt-1 text-sm text-slate-500">Emails the API would send. Available only when the API runs with the dev environment.</p>
        {error && <p className="text-sm text-red-600">{errorMessage(error)}</p>}
        <div className="space-y-3">
          {data?.map((m) => (
            <div key={m.id} className="card p-4 text-sm">
              <div className="flex justify-between text-xs text-slate-500"><span>To {m.recipient}</span><span>{formatDate(m.createdAt, true)}</span></div>
              <p className="mt-1 font-medium text-navy-900">{m.subject}</p>
              <p className="mt-1 whitespace-pre-wrap break-words text-slate-600">
                {m.body.split(/(https?:\/\/\S+)/g).map((part, i) => /^https?:\/\//.test(part) ? <a key={i} className="text-teal-700 underline" href={part}>{part}</a> : part)}
              </p>
            </div>
          ))}
          {data && !data.length && <p className="text-sm text-slate-500">No messages yet.</p>}
        </div>
      </main>
    </div>
  );
}
