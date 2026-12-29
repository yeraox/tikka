import { api } from './client'
import type {
  Account, AdminSummary, ChangeRequest, Checkout, EventCard, EventDetail, EventRequest, EventStatus, Granted, ManagedEvent, Occupancy, Order,
  OrganizerRow, Purchase, Recommendation, Refund,
  Reservation, ReservationRequest, ReviewDetail, ReviewSummary, Seat, SystemStatus,
  Ticket, Venue, ZoneAvailability, ZoneSales,
} from './types'

export const auth = {
  me: () => api.get<Account>('/api/auth/me'),
  login: (email: string, password: string) => api.post<Account>('/api/auth/login', { email, password }),
  register: (email: string, password: string) => api.post<Account>('/api/auth/register', { email, password }),
  rename: (displayName: string) => api.put<Account>('/api/auth/me', { displayName }),
  changePassword: (current: string, next: string) => api.post<void>('/api/auth/password', { current, next }),
  logout: () => api.post<void>('/api/auth/logout'),
}

export const catalog = {
  list: (signal?: AbortSignal) => api.get<EventCard[]>('/api/events', signal),
  eventAvailability: (eventId: number | string, signal?: AbortSignal) =>
    api.get<ZoneAvailability[]>(`/api/events/${eventId}/availability`, signal),
  event: (id: number | string, signal?: AbortSignal) => api.get<EventDetail>(`/api/events/${id}`, signal),
  seats: (eventId: number | string, zoneId: number, signal?: AbortSignal) =>
    api.get<Seat[]>(`/api/events/${eventId}/zones/${zoneId}/seats`, signal),
  recommendations: (eventId: number | string, params: { quantity: number; budget?: number; accessible?: boolean }, signal?: AbortSignal) => {
    const query = new URLSearchParams({ quantity: String(params.quantity) })
    if (params.budget) query.set('budget', String(params.budget))
    if (params.accessible) query.set('accessible', 'true')
    return api.get<Recommendation[]>(`/api/events/${eventId}/recommendations?${query}`, signal)
  },
}

export const booking = {
  checkout: (eventId: number | string) => api.post<Checkout>(`/api/events/${eventId}/checkout`),
  leave: (eventId: number | string) => api.delete(`/api/events/${eventId}/checkout`),
  purchase: (eventId: number | string, signal?: AbortSignal) => api.get<Purchase>(`/api/me/events/${eventId}/purchase`, signal),
  reserve: (eventId: number | string, request: ReservationRequest) => api.post<Reservation>(`/api/events/${eventId}/reservations`, request),
  mine: (signal?: AbortSignal) => api.get<Reservation[]>('/api/reservations', signal),
  one: (id: string, signal?: AbortSignal) => api.get<Reservation>(`/api/reservations/${id}`, signal),
  extend: (id: string) => api.post<Reservation>(`/api/reservations/${id}/extend`),
  release: (id: string) => api.delete(`/api/reservations/${id}`),
}

export const orders = {
  pay: (reservationId: string, cardNumber: string) => api.post<Order>(`/api/reservations/${reservationId}/orders`, { cardNumber }),
  one: (id: string, signal?: AbortSignal) => api.get<Order>(`/api/orders/${id}`, signal),
  tickets: (signal?: AbortSignal) => api.get<Ticket[]>('/api/tickets', signal),
  refunds: (signal?: AbortSignal) => api.get<Refund[]>('/api/orders/refunds', signal),
  /** The same places, or others of the same zone, in another date of the event. */
  changeFunction: (id: string, body: { eventId: number; seatIds?: number[]; accessibilityDeclared?: boolean }) =>
    api.post<Order>(`/api/orders/${id}/function`, body),
}

export const organizer = {
  venues: (signal?: AbortSignal) => api.get<Venue[]>('/api/organizer/venues', signal),
  events: (signal?: AbortSignal) => api.get<ManagedEvent[]>('/api/organizer/events', signal),
  event: (id: number | string, signal?: AbortSignal) => api.get<ManagedEvent>(`/api/organizer/events/${id}`, signal),
  create: (body: EventRequest) => api.post<ManagedEvent>('/api/organizer/events', body),
  update: (id: number, body: EventRequest) => api.put<ManagedEvent>(`/api/organizer/events/${id}`, body),
  reopen: (id: number, saleOpensAt: string, saleClosesAt: string) =>
    api.post<ManagedEvent>(`/api/organizer/events/${id}/reopen`, { saleOpensAt, saleClosesAt }),
  withdraw: (id: number) => api.post<ManagedEvent>(`/api/organizer/events/${id}/withdraw`),
  remove: (id: number) => api.delete(`/api/organizer/events/${id}`),
  submit: (id: number) => api.post<ManagedEvent>(`/api/organizer/events/${id}/submit`),
  cancel: (id: number, reason: string) => api.post<ManagedEvent>(`/api/organizer/events/${id}/cancel`, { reason }),
  askForChanges: (id: number, body: ChangeRequest) => api.post<ManagedEvent>(`/api/organizer/events/${id}/changes`, body),
  withdrawChanges: (id: number) => api.delete<ManagedEvent>(`/api/organizer/events/${id}/changes`),
  sales: (id: number, signal?: AbortSignal) => api.get<ZoneSales[]>(`/api/organizer/events/${id}/sales`, signal),
  calendar: (from: string, to: string, venueId: number | undefined, except: number | undefined, signal?: AbortSignal) =>
    api.get<Occupancy>(`/api/organizer/calendar?${new URLSearchParams({ from, to, venueId: String(venueId ?? 0), except: String(except ?? 0) })}`, signal),
}

export const admin = {
  events: (status: EventStatus, signal?: AbortSignal) => api.get<ReviewSummary[]>(`/api/admin/events?status=${status}`, signal),
  changes: (signal?: AbortSignal) => api.get<ReviewSummary[]>('/api/admin/changes', signal),
  acceptChanges: (id: number) => api.post<ReviewDetail>(`/api/admin/events/${id}/changes/accept`),
  rejectChanges: (id: number, reason: string) => api.post<ReviewDetail>(`/api/admin/events/${id}/changes/reject`, { reason }),
  preview: (id: number | string, signal?: AbortSignal) => api.get<EventDetail>(`/api/admin/events/${id}/preview`, signal),
  summary: (signal?: AbortSignal) => api.get<AdminSummary>('/api/admin/summary', signal),
  organizers: (signal?: AbortSignal) => api.get<OrganizerRow[]>('/api/admin/organizers', signal),
  system: (signal?: AbortSignal) => api.get<SystemStatus>('/api/admin/system', signal),
  event: (id: number | string, signal?: AbortSignal) => api.get<ReviewDetail>(`/api/admin/events/${id}`, signal),
  approve: (id: number) => api.post<ReviewDetail>(`/api/admin/events/${id}/approve`),
  reject: (id: number, reason: string) => api.post<ReviewDetail>(`/api/admin/events/${id}/reject`, { reason }),
  grant: (email: string) => api.post<Granted>('/api/admin/organizers', { email }),
}
