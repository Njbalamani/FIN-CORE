import { Navigate, Outlet, useLocation } from 'react-router-dom';
import { canAccess, useAuth, type AccessArea } from '../lib/auth';
import { LoadingBlock } from './ui';

export function ProtectedRoute({ area }: { area?: AccessArea }) {
  const { isAuthenticated, loading, user } = useAuth();
  const location = useLocation();

  if (loading) {
    return (
      <div className="route-loading">
        <LoadingBlock label="Verifying session" />
      </div>
    );
  }

  if (!isAuthenticated) {
    return <Navigate to="/login" replace state={{ from: location.pathname }} />;
  }

  if (area && !canAccess(area, user?.role)) {
    return <Navigate to="/dashboard" replace />;
  }

  return <Outlet />;
}
