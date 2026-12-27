import { Navigate, Outlet, useLocation } from 'react-router'
import { useAuth } from '../../app/AuthProvider'
import { Loading } from '../../components/StateMessage'
import { ForbiddenPage } from '../../pages/ErrorPages'
import { homeOf } from './homes'

/**
 * The storefront is for buyers and visitors. Organizers and administrators have their own home: at "/" they
 * go there, and any other storefront page answers 403.
 */
export function ForBuyers() {
  const { status, account } = useAuth()
  const { pathname } = useLocation()
  if (status === 'loading') return <Loading />
  if (account && account.role !== 'BUYER') {
    return pathname === '/' ? <Navigate to={homeOf(account.role)} replace /> : <ForbiddenPage />
  }
  return <Outlet />
}
