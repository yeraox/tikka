import { http, HttpResponse } from 'msw'
import { at, organizerAccount, session } from './fixtures'
import { server } from './server'

const DAY = 60 * 24

/** An event as its organizer sees it (OrganizerController.EventView). */
export const managed = (overrides: Record<string, unknown> = {}) => ({
  id: 7, name: 'Noches de Cámara', venueId: 5, venueName: 'Teatro Alameda', status: 'APPROVED', startsAt: at(DAY * 30),
  saleOpensAt: at(DAY), saleClosesAt: at(DAY + 120), purchaseLimit: 4, rejectionReason: null, category: 'MUSIC',
  sales: { sold: 0, capacity: 100, revenue: '0.00' },
  zones: [{ zoneId: 11, zoneName: 'Platea', type: 'SEATED', price: '58.00', capacity: null }], ...overrides,
})

export const theatre = { id: 5, name: 'Teatro Alameda', type: 'THEATRE', zones: [{ id: 11, name: 'Platea', type: 'SEATED' }] }

/** The signed-in organizer with those events and venues. */
export function organizing(events: ReturnType<typeof managed>[], venues: unknown[] = [theatre]) {
  session(organizerAccount)
  server.use(
    http.get('*/api/organizer/events', () => HttpResponse.json(events)),
    http.get('*/api/organizer/venues', () => HttpResponse.json(venues)),
    ...events.map((e) => http.get(`*/api/organizer/events/${e.id}`, () => HttpResponse.json(e))),
  )
}
