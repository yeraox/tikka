import { catalog, booking } from '../../api/endpoints'
import type { EventDetail, Reservation, Seat, Zone } from '../../api/types'

export interface ReservationSummary {
  reservation: Reservation
  event: EventDetail
  zone: Zone
  seats: Seat[]
  total: number
}

/** A reservation with what the person needs to read it: event, zone, seat rows and numbers, total. */
export async function loadReservationSummary(id: string, signal: AbortSignal): Promise<ReservationSummary> {
  const reservation = await booking.one(id, signal)
  return summarize(reservation, signal)
}

export async function summarize(reservation: Reservation, signal?: AbortSignal): Promise<ReservationSummary> {
  const event = await catalog.event(reservation.eventId, signal)
  const zone = event.zones.find((z) => z.id === reservation.zoneId) ?? event.zones[0]
  const seats = reservation.seatIds.length
    ? (await catalog.seats(reservation.eventId, reservation.zoneId, signal)).filter((s) => reservation.seatIds.includes(s.id))
    : []
  return { reservation, event, zone, seats, total: Number(zone.price) * reservation.quantity }
}

export function seatRange(seats: Seat[]): { rows: string; numbers: string } {
  const sorted = [...seats].sort((a, b) => a.number - b.number)
  const consecutive = sorted.every((s, i) => i === 0 || s.number === sorted[i - 1].number + 1)
  return {
    rows: [...new Set(sorted.map((s) => s.row))].join(', '),
    numbers: consecutive && sorted.length > 1 ? `${sorted[0].number}–${sorted.at(-1)!.number}` : sorted.map((s) => s.number).join(', '),
  }
}
