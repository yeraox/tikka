import { useLocation } from 'react-router'
import { booking } from '../../api/endpoints'
import { useAuth } from '../../app/AuthProvider'
import { useQuery } from '../../hooks/useQuery'

/** The signed-in person's active reservations, asked again on every navigation. */
export function useMyReservations() {
  const { account } = useAuth()
  const isBuyer = account?.role === 'BUYER'
  const { pathname } = useLocation()
  return useQuery((signal) => (isBuyer ? booking.mine(signal) : Promise.resolve([])), [isBuyer, pathname])
}
