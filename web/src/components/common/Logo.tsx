import { Link } from 'react-router-dom';

export function Logo({ to = '/', light = false }: { to?: string; light?: boolean }) {
  return (
    <Link to={to} className="flex items-center gap-2 font-semibold tracking-tight">
      <img src="/favicon.svg" alt="" className="h-8 w-8" />
      <span className={light ? 'text-white' : 'text-navy-900'}>CloudVault</span>
    </Link>
  );
}
