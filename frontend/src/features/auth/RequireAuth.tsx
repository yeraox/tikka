import { Navigate, Outlet, useLocation } from 'react-router'
import type { Role } from '../../api/types'
import { useAuth } from '../../app/AuthProvider'
import { Loading } from '../../components/StateMessage'
import { ForbiddenPage } from '../../pages/ErrorPages'

/** Without a session, go to sign in and come back; with the wrong role, say so (403). */
export function RequireAuth({ roles }: { roles?: Role[] }) {
  const { status, account } = useAuth()
  const location = useLocation()
  if (status === 'loading') return <Loading />
  if (!account) {
    const back = location.pathname + location.search
    return <Navigate to={`/acceso?volver=${encodeURIComponent(back)}`} replace />
  }
  if (roles && !roles.includes(account.role)) return <ForbiddenPage />
  return <Outlet />
}
