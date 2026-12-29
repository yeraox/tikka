import type { Ticket } from '../../api/types'
import type { MessageKey } from '../../i18n/messages'

type T = (key: MessageKey, vars?: Record<string, string | number>) => string

/** "Platea · fila F · asiento 12", or "Pista · sin asiento asignado" in a general zone. */
export const ticketPlace = (ticket: Ticket, t: T) =>
  ticket.row !== null && ticket.number !== null
    ? t('tickets.seat', { zone: ticket.zoneName, row: ticket.row, number: ticket.number })
    : t('tickets.general', { zone: ticket.zoneName })

export function groupByEvent(tickets: Ticket[]): { eventId: number; eventName: string; startsAt: string; tickets: Ticket[] }[] {
  const groups = new Map<number, { eventId: number; eventName: string; startsAt: string; tickets: Ticket[] }>()
  for (const ticket of tickets) {
    const group = groups.get(ticket.eventId) ?? { eventId: ticket.eventId, eventName: ticket.eventName, startsAt: ticket.startsAt, tickets: [] }
    group.tickets.push(ticket)
    groups.set(ticket.eventId, group)
  }
  return [...groups.values()].sort((a, b) => a.startsAt.localeCompare(b.startsAt))
}

/** Seats in a row, "12–13" when consecutive, "12, 14" otherwise. */
export function seatNumbers(numbers: number[]): string {
  const sorted = [...numbers].sort((a, b) => a - b)
  const consecutive = sorted.every((n, i) => i === 0 || n === sorted[i - 1] + 1)
  return consecutive && sorted.length > 1 ? `${sorted[0]}–${sorted.at(-1)}` : sorted.join(', ')
}

/** The tickets bought together, in the order they were bought. */
export function groupByOrder(tickets: Ticket[]): { orderId: string; tickets: Ticket[] }[] {
  const groups = new Map<string, Ticket[]>()
  for (const ticket of tickets) groups.set(ticket.orderId, [...(groups.get(ticket.orderId) ?? []), ticket])
  return [...groups].map(([orderId, list]) => ({ orderId, tickets: list }))
}

/** One line for a purchase: "2 entradas · Platea · fila F · asientos 12–13", or the place itself for one ticket. */
export function purchaseSummary(tickets: Ticket[], t: T): string {
  if (tickets.length === 1) return ticketPlace(tickets[0], t)
  // One reservation is always of one zone.
  const zone = tickets[0].zoneName
  const rows = new Set(tickets.map((x) => x.row))
  const [row] = rows
  if (rows.size === 1 && row !== null && tickets.every((x) => x.number !== null)) {
    return t('tickets.group', { count: tickets.length, zone, row, seats: seatNumbers(tickets.map((x) => x.number as number)) })
  }
  return t('tickets.groupPlaces', { count: tickets.length, zone })
}
