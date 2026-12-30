import { readUser } from '@/utils/session';
import { hasAccess } from '@/config/access';
import { Navigate, Outlet, useLocation } from 'react-router-dom';

interface ProtectedRouteProps {
  allowedRoles: string[];
}

const ProtectedRoute = ({ allowedRoles }: ProtectedRouteProps) => {
  const { pathname } = useLocation();
  const user = readUser();
  if (!user) return <Navigate to="/login" replace />;

  if (!hasAccess(user.roles, allowedRoles)) {
    if (user.roles.includes('PATIENT')) return <Navigate to="/portal/dashboard" replace />;
    return <Navigate to={pathname === '/dashboard' ? '/login' : '/dashboard'} replace />;
  }

  // Nếu có quyền -> Cho hiển thị nội dung bên trong (Outlet)
  return <Outlet />;
};

export default ProtectedRoute;
