import { http, HttpResponse } from 'msw'
import { server } from './server'

/** Shapes copied from the backend records (EventController, AvailabilityController, ReservationView, OrderViews...). */
export const at = (minutes: number) => new Date(Date.now() + minutes * 60_000).toISOString()

export const buyer = { id: 2, email: 'buyer@tikka.test', role: 'BUYER' }
export const organizerAccount = { id: 1, email: 'organizer@tikka.test', role: 'ORGANIZER' }
export const adminAccount = { id: 3, email: 'admin@tikka.test', role: 'ADMIN' }

export function session(account: typeof buyer | null) {
  server.use(
    http.get('*/api/auth/me', () =>
      account ? HttpResponse.json(account) : HttpResponse.json({ status: 401, code: 'AUTHENTICATION_REQUIRED' }, { status: 401 }),
    ),
    http.get('*/api/reservations', () => HttpResponse.json([])),
  )
}

export const problem = (status: number, code: string) =>
  HttpResponse.json({ status, code, title: code }, { status, headers: { 'Content-Type': 'application/problem+json' } })

export const zones = [
  { id: 11, name: 'Platea', type: 'SEATED', price: 58.0 },
  { id: 12, name: 'Anfiteatro', type: 'SEATED', price: 42.0 },
  { id: 13, name: 'Pista', type: 'GENERAL', price: 28.0 },
]

export function eventDetail(overrides: Record<string, unknown> = {}) {
  return {
    id: 1,
    name: 'Noches de Cámara',
    startsAt: at(60 * 24 * 7),
    saleOpensAt: at(-60),
    saleClosesAt: at(60 * 5),
    category: 'MUSIC',
    venue: { id: 5, name: 'Teatro Alameda', type: 'THEATRE' },
    zones,
    purchaseLimit: 4,
    ...overrides,
  }
}

/**
 * The event as the API gives it: detail, availability per zone and of the whole event, the buyer's purchase
 * session (checkout) and what the buyer already has in it.
 */
export function anEvent(
  overrides: Record<string, unknown> = {},
  availability: Record<number, [number, number]> = {},
  purchase: { bought?: number; held?: number } = {},
) {
  const detail = eventDetail(overrides)
  const free = (zoneId: number) => availability[zoneId] ?? [100, 60]
  const limit = (detail.purchaseLimit as number) ?? 4
  const bought = purchase.bought ?? 0
  const held = purchase.held ?? 0
  server.use(
    http.get(`*/api/events/${detail.id}`, () => HttpResponse.json(detail)),
    http.get(`*/api/events/${detail.id}/zones/:zoneId/availability`, ({ params }) => {
      const [capacity, available] = free(Number(params.zoneId))
      return HttpResponse.json({ capacity, available })
    }),
    http.get(`*/api/events/${detail.id}/availability`, () =>
      HttpResponse.json((detail.zones as { id: number }[]).map((z) => {
        const [capacity, available] = free(z.id)
        return { zoneId: z.id, capacity, available }
      })),
    ),
    http.post(`*/api/events/${detail.id}/checkout`, () =>
      HttpResponse.json({ eventId: detail.id, expiresAt: at(9.5), extended: false })),
    http.get(`*/api/me/events/${detail.id}/purchase`, () =>
      HttpResponse.json({ purchaseLimit: limit, bought, held, remaining: bought > 0 ? 0 : Math.max(0, limit - held) })),
  )
  return detail
}

/** One card of GET /api/events (storefront CatalogController.EventCard). */
export function card(overrides: Record<string, unknown> = {}) {
  return {
    id: 1, name: 'Noches de Cámara', startsAt: at(60 * 24 * 7), saleOpensAt: at(-60), saleClosesAt: at(60 * 5), category: 'MUSIC',
    venue: { id: 5, name: 'Teatro Alameda', type: 'THEATRE' }, minPrice: 28.0, saleState: 'ON_SALE', ...overrides,
  }
}

export function catalogList(cards: ReturnType<typeof card>[]) {
  server.use(http.get('*/api/events', () => HttpResponse.json(cards)))
}

export function seat(id: number, row: string, number: number, status = 'FREE', extra: Record<string, unknown> = {}) {
  return { id, row, number, x: number, y: row.charCodeAt(0) - 64, accessible: false, companionSeatId: null, block: 1, status, ...extra }
}
