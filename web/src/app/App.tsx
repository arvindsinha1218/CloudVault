import { useEffect } from 'react';
import { Navigate, Route, Routes, useLocation } from 'react-router-dom';
import { useAuth } from '../store/auth';
import { restoreSession } from '../services/api';
import { AppLayout } from '../components/layout/AppLayout';
import { Spinner } from '../components/common/Spinner';
import { Toaster } from '../components/common/Toaster';
import Landing from '../pages/Landing';
import Login from '../pages/Login';
import Register from '../pages/Register';
import ForgotPassword from '../pages/ForgotPassword';
import ResetPassword from '../pages/ResetPassword';
import MyDrive from '../pages/MyDrive';
import Shared from '../pages/Shared';
import Recent from '../pages/Recent';
import Starred from '../pages/Starred';
import Trash from '../pages/Trash';
import Search from '../pages/Search';
import Storage from '../pages/Storage';
import Sharing from '../pages/Sharing';
import Team from '../pages/Team';
import Billing from '../pages/Billing';
import Checkout from '../pages/Checkout';
import Invoice from '../pages/Invoice';
import Settings from '../pages/Settings';
import Admin from '../pages/Admin';
import PublicShare from '../pages/PublicShare';
import DevOutbox from '../pages/DevOutbox';
import Legal from '../pages/Legal';
import NotFound from '../pages/NotFound';

function RequireAuth({ children }: { children: JSX.Element }) {
  const status = useAuth((s) => s.status);
  const location = useLocation();
  if (status === 'loading') return <FullPageSpinner />;
  if (status === 'anon') return <Navigate to={`/login?next=${encodeURIComponent(location.pathname + location.search)}`} replace />;
  return children;
}

function RequireAdmin({ children }: { children: JSX.Element }) {
  const user = useAuth((s) => s.user);
  return user?.platformRole === 'ADMIN' ? children : <Navigate to="/drive" replace />;
}

function GuestOnly({ children }: { children: JSX.Element }) {
  const status = useAuth((s) => s.status);
  if (status === 'loading') return <FullPageSpinner />;
  return status === 'authed' ? <Navigate to="/drive" replace /> : children;
}

function FullPageSpinner() {
  return (
    <div className="flex h-full items-center justify-center">
      <Spinner className="h-8 w-8" />
    </div>
  );
}

export function App() {
  useEffect(() => {
    void restoreSession();
  }, []);

  return (
    <>
      <Routes>
        <Route path="/" element={<Landing />} />
        <Route path="/pricing" element={<Landing scrollTo="pricing" />} />
        <Route path="/terms" element={<Legal doc="terms" />} />
        <Route path="/privacy" element={<Legal doc="privacy" />} />
        <Route path="/login" element={<GuestOnly><Login /></GuestOnly>} />
        <Route path="/register" element={<GuestOnly><Register /></GuestOnly>} />
        <Route path="/forgot-password" element={<ForgotPassword />} />
        <Route path="/reset-password" element={<ResetPassword />} />
        <Route path="/s/:token" element={<PublicShare />} />
        <Route path="/dev/outbox" element={<DevOutbox />} />
        <Route element={<RequireAuth><AppLayout /></RequireAuth>}>
          <Route path="/drive" element={<MyDrive />} />
          <Route path="/drive/folder/:folderId" element={<MyDrive />} />
          <Route path="/shared" element={<Shared />} />
          <Route path="/recent" element={<Recent />} />
          <Route path="/starred" element={<Starred />} />
          <Route path="/trash" element={<Trash />} />
          <Route path="/search" element={<Search />} />
          <Route path="/storage" element={<Storage />} />
          <Route path="/sharing" element={<Sharing />} />
          <Route path="/team" element={<Team />} />
          <Route path="/billing" element={<Billing />} />
          <Route path="/billing/checkout/:paymentId" element={<Checkout />} />
          <Route path="/billing/invoice/:paymentId" element={<Invoice />} />
          <Route path="/settings" element={<Settings />} />
          <Route path="/admin" element={<RequireAdmin><Admin /></RequireAdmin>} />
        </Route>
        <Route path="*" element={<NotFound />} />
      </Routes>
      <Toaster />
    </>
  );
}
