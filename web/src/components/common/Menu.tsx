import { useEffect, useRef, useState, type ReactNode } from 'react';
import { MoreVertical } from 'lucide-react';
import { cx } from '../../utils/format';

export interface MenuItem {
  label: string;
  icon?: ReactNode;
  onClick: () => void;
  danger?: boolean;
  disabled?: boolean;
  hidden?: boolean;
}

/** Accessible kebab menu: opens with click/Enter, arrow-key navigation, closes on Escape/outside click. */
export function Menu({ items, label = 'More actions', trigger }: { items: MenuItem[]; label?: string; trigger?: ReactNode }) {
  const [open, setOpen] = useState(false);
  const ref = useRef<HTMLDivElement>(null);
  useEffect(() => {
    if (!open) return;
    const onDoc = (e: MouseEvent) => !ref.current?.contains(e.target as Node) && setOpen(false);
    document.addEventListener('mousedown', onDoc);
    setTimeout(() => ref.current?.querySelector<HTMLElement>('[role=menuitem]')?.focus(), 0);
    return () => document.removeEventListener('mousedown', onDoc);
  }, [open]);
  const visible = items.filter((i) => !i.hidden);
  const onKey = (e: React.KeyboardEvent) => {
    const els = Array.from(ref.current?.querySelectorAll<HTMLElement>('[role=menuitem]:not([disabled])') ?? []);
    const idx = els.indexOf(document.activeElement as HTMLElement);
    if (e.key === 'ArrowDown') { e.preventDefault(); els[(idx + 1) % els.length]?.focus(); }
    if (e.key === 'ArrowUp') { e.preventDefault(); els[(idx - 1 + els.length) % els.length]?.focus(); }
    if (e.key === 'Escape') setOpen(false);
  };
  return (
    <div className="relative" ref={ref} onKeyDown={onKey} onClick={(e) => e.stopPropagation()} onDoubleClick={(e) => e.stopPropagation()}>
      <button className="btn-ghost p-1.5" aria-haspopup="menu" aria-expanded={open} aria-label={label} onClick={() => setOpen((o) => !o)}>
        {trigger ?? <MoreVertical className="h-4 w-4" />}
      </button>
      {open && (
        <div role="menu" className="absolute right-0 z-40 mt-1 w-52 overflow-hidden rounded-xl border border-slate-200 bg-white py-1 shadow-lg">
          {visible.map((i) => (
            <button
              key={i.label}
              role="menuitem"
              disabled={i.disabled}
              className={cx(
                'flex w-full items-center gap-2.5 px-3.5 py-2 text-left text-sm focus:bg-slate-100 focus:outline-none disabled:opacity-40',
                i.danger ? 'text-red-600 hover:bg-red-50' : 'text-slate-700 hover:bg-slate-50',
              )}
              onClick={() => {
                setOpen(false);
                i.onClick();
              }}
            >
              {i.icon}
              {i.label}
            </button>
          ))}
        </div>
      )}
    </div>
  );
}
