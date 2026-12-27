import type { Reservation } from '../../api/types'

/** Ten minutes, fifteen once extended: the length the fader is drawn against. */
export const reservationWindow = (reservation: Pick<Reservation, 'extended'>) => (reservation.extended ? 900 : 600)
