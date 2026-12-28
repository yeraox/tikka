import { api } from './client'
import type {
  Account, Availability, Checkout, EventCard, EventDetail, EventRequest, Granted, ManagedEvent, Order, Purchase, Recommendation,
  Reservation, ReservationRequest, ReviewDetail, ReviewSummary, Seat, Ticket, Venue, ZoneAvailability,
} from './types'

export const auth = {
  me: () => api.get<Account>('/api/auth/me'),
  login: (email: string, password: string) => api.post<Account>('/api/auth/login', { email, password }),
  register: (email: string, password: string) => api.post<Account>('/api/auth/register', { email, password }),
  logout: () => api.post<void>('/api/auth/logout'),
}

export const catalog = {
  list: (signal?: AbortSignal) => api.get<EventCard[]>('/api/events', signal),
  eventAvailability: (eventId: number | string, signal?: AbortSignal) =>
    api.get<ZoneAvailability[]>(`/api/events/${eventId}/availability`, signal),
  event: (id: number | string, signal?: AbortSignal) => api.get<EventDetail>(`/api/events/${id}`, signal),
  availability: (eventId: number | string, zoneId: number, signal?: AbortSignal) =>
    api.get<Availability>(`/api/events/${eventId}/zones/${zoneId}/availability`, signal),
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
}

export const organizer = {
  venues: (signal?: AbortSignal) => api.get<Venue[]>('/api/organizer/venues', signal),
  events: (signal?: AbortSignal) => api.get<ManagedEvent[]>('/api/organizer/events', signal),
  event: (id: number | string, signal?: AbortSignal) => api.get<ManagedEvent>(`/api/organizer/events/${id}`, signal),
  create: (body: EventRequest) => api.post<ManagedEvent>('/api/organizer/events', body),
  update: (id: number, body: EventRequest) => api.put<ManagedEvent>(`/api/organizer/events/${id}`, body),
  reopen: (id: number, saleOpensAt: string, saleClosesAt: string) =>
    api.post<ManagedEvent>(`/api/organizer/events/${id}/reopen`, { saleOpensAt, saleClosesAt }),
  submit: (id: number) => api.post<ManagedEvent>(`/api/organizer/events/${id}/submit`),
}

export const admin = {
  queue: (signal?: AbortSignal) => api.get<ReviewSummary[]>('/api/admin/events?status=IN_REVIEW', signal),
  event: (id: number | string, signal?: AbortSignal) => api.get<ReviewDetail>(`/api/admin/events/${id}`, signal),
  approve: (id: number) => api.post<ReviewDetail>(`/api/admin/events/${id}/approve`),
  reject: (id: number, reason: string) => api.post<ReviewDetail>(`/api/admin/events/${id}/reject`, { reason }),
  grant: (email: string) => api.post<Granted>('/api/admin/organizers', { email }),
}
