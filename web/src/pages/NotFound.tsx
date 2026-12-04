import { Link } from 'react-router-dom';
import { PublicHeader } from '../components/layout/PublicLayout';

export default function NotFound() {
  return (
    <div className="min-h-screen bg-slate-50">
      <PublicHeader />
      <main className="mx-auto max-w-md px-4 py-24 text-center">
        <p className="text-6xl font-bold text-teal-600">404</p>
        <h1 className="mt-4 text-xl font-semibold text-navy-900">Page not found</h1>
        <p className="mt-2 text-sm text-slate-500">The page you're looking for doesn't exist or was moved.</p>
        <Link to="/" className="btn-primary mt-6">Go home</Link>
      </main>
    </div>
  );
}
