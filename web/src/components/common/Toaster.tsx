import { CheckCircle2, Info, XCircle, X } from 'lucide-react';
import { useToasts } from '../../store/ui';

export function Toaster() {
  const { toasts, dismiss } = useToasts();
  return (
    <div className="pointer-events-none fixed bottom-4 left-1/2 z-[60] flex w-full max-w-md -translate-x-1/2 flex-col gap-2 px-4" aria-live="polite">
      {toasts.map((t) => (
        <div key={t.id} className="pointer-events-auto flex items-start gap-3 rounded-xl bg-navy-900 px-4 py-3 text-sm text-white shadow-lg">
          {t.kind === 'success' && <CheckCircle2 className="mt-0.5 h-4 w-4 shrink-0 text-teal-400" />}
          {t.kind === 'error' && <XCircle className="mt-0.5 h-4 w-4 shrink-0 text-red-400" />}
          {t.kind === 'info' && <Info className="mt-0.5 h-4 w-4 shrink-0 text-sky-300" />}
          <span className="flex-1">{t.message}</span>
          <button onClick={() => dismiss(t.id)} aria-label="Dismiss" className="text-slate-400 hover:text-white">
            <X className="h-4 w-4" />
          </button>
        </div>
      ))}
    </div>
  );
}
