/** Shapes of the backend answers (records in com.tikka.*). */
export type Role = 'BUYER' | 'ORGANIZER' | 'ADMIN'
export type Category = 'MUSIC' | 'THEATRE' | 'DANCE' | 'SPORT' | 'OTHER'
export const CATEGORIES: Category[] = ['MUSIC', 'THEATRE', 'DANCE', 'SPORT', 'OTHER']

export interface Account {
  id: number
  email: string
  role: Role
  displayName?: string | null
}

export interface EventSummary {
  id: number
  name: string
  startsAt: string
  saleOpensAt: string
  saleClosesAt: string
  /** Added in phase 10; older backends omit it (treated as OTHER). */
  category?: Category
  /** Chosen by the organizer in the gallery (lib/covers.ts); without one, that of its category. */
  cover?: string | null
}

export interface Zone {
  id: number
  name: string
  type: 'SEATED' | 'GENERAL'
  price: number | string
}

export type VenueType = 'STADIUM' | 'ARENA' | 'ROUND_ARENA' | 'THEATRE' | 'CLUB' | 'FESTIVAL'
export const VENUE_TYPES: VenueType[] = ['STADIUM', 'ARENA', 'ROUND_ARENA', 'THEATRE', 'CLUB', 'FESTIVAL']

export interface VenueRef {
  id: number
  name: string
  type?: VenueType
}

export interface EventDetail extends EventSummary {
  venue: VenueRef
  zones: Zone[]
  purchaseLimit?: number
  durationMinutes?: number
  /** Every date of the event, this one included; each one is an event of its own to buy in. */
  functions?: { id: number; startsAt: string }[]
}

export const DEFAULT_PURCHASE_LIMIT = 4

export type SaleState = 'ON_SALE' | 'NOT_YET' | 'SOLD_OUT' | 'CLOSED'

/** One card of the catalogue: GET /api/events. */
export interface EventCard extends EventSummary {
  venue: VenueRef
  minPrice: number | null
  saleState: SaleState
  /** How many dates are left, and the last one. */
  functions?: number
  lastStartsAt?: string
}

export interface ZoneAvailability {
  zoneId: number
  capacity: number
  available: number
}

/** What the signed-in buyer has in an event. */
export interface Purchase {
  purchaseLimit: number
  bought: number
  held: number
  remaining: number
}

/** The buyer's purchase session in an event: reservations end when it ends. */
export interface Checkout {
  eventId: number
  expiresAt: string
  extended: boolean
}

export interface Availability {
  capacity: number
  available: number
}

export type SeatStatus = 'FREE' | 'HELD' | 'SOLD'

export interface Seat {
  id: number
  row: string
  number: number
  x: number
  y: number
  accessible: boolean
  companionSeatId: number | null
  /** Seats of a row with the same block have no aisle between them. */
  block: number
  status: SeatStatus
}

export interface Recommendation {
  zoneId: number
  zoneName: string
  quantity: number
  pricePerPlace: string
  total: string
  score: number
  seats: { id: number; row: string; number: number }[]
}

export interface Reservation {
  id: string
  eventId: number
  zoneId: number
  seatIds: number[]
  quantity: number
  expiresAt: string
  extended: boolean
  status: string
}

export interface ReservationRequest {
  zoneId: number
  seatIds?: number[]
  quantity?: number
  accessibilityDeclared?: boolean
}

export interface Ticket {
  code: string
  orderId: string
  eventId: number
  eventName: string
  startsAt: string
  zoneName: string
  row: string | null
  number: number | null
  durationMinutes?: number
  category?: Category
  cover?: string | null
  venueName?: string
  venueType?: VenueType
  zoneId?: number
  seatId?: number | null
}

/** A purchase whose money was given back; `reason` is that of the organizer who cancelled the event. */
export interface Refund {
  orderId: string
  eventName: string
  startsAt: string
  quantity: number
  amount: string
  reason: string | null
}

export type OrderStatus = 'PENDING' | 'PAID' | 'FAILED' | 'EXPIRED' | 'REFUNDED'

export interface Order {
  id: string
  status: OrderStatus
  reservationId: string
  eventId: number
  zoneId: number
  quantity: number
  amount: string
  attempt: number
  cardLast4: string
  tickets: Ticket[]
}

export type EventStatus = 'DRAFT' | 'IN_REVIEW' | 'APPROVED' | 'REJECTED' | 'CANCELLED'

/** What an organizer asks to change in an approved event. */
export interface Change {
  reason: string
  name: string
  starts: string[]
  prices: Record<string, number>
  status: 'PENDING' | 'ACCEPTED' | 'REJECTED' | 'WITHDRAWN'
  answer: string | null
  askedAt: string
}

export interface ChangeRequest {
  name: string
  starts: string[]
  prices: { zoneId: number; price: string }[]
  reason: string
}

export interface ManagedZone {
  zoneId: number
  zoneName: string
  type: 'SEATED' | 'GENERAL'
  price: string
  capacity: number | null
}

export interface ManagedEvent {
  id: number
  name: string
  venueId: number
  venueName: string
  status: EventStatus
  startsAt: string
  saleOpensAt: string
  saleClosesAt: string
  purchaseLimit: number
  rejectionReason: string | null
  /** Paid tickets, places on sale and what they brought in. */
  sales: { sold: number; capacity: number; revenue: string }
  category?: Category
  cover?: string | null
  durationMinutes?: number
  functions?: { id: number; startsAt: string; sold: number; capacity: number }[]
  cancellationReason?: string | null
  reopened?: boolean
  change?: Change | null
  zones: ManagedZone[]
}

export interface ZoneSales { functionId: number; zoneId: number; sold: number; revenue: string; capacity: number }

export interface Taken { startsAt: string; endsAt: string }

/** The hours that others have taken, without saying who. */
export interface Occupancy { sales: Taken[]; venue: Taken[] }

export interface Venue {
  id: number
  name: string
  type?: VenueType
  /** The kinds of event that it hosts; all of them if it does not say. */
  categories?: Category[]
  zones: { id: number; name: string; type: 'SEATED' | 'GENERAL' }[]
}

export interface EventRequest {
  venueId: number
  name: string
  startsAt: string
  saleOpensAt: string
  saleClosesAt: string
  purchaseLimit: number
  category: Category
  durationMinutes: number
  otherDates: string[]
  cover: string | null
  zones: { zoneId: number; price: string; capacity: number | null }[]
}

export interface ReviewSummary {
  id: number
  name: string
  organizerEmail: string
  venueName: string
  startsAt: string
  saleOpensAt: string
  saleClosesAt: string
  status: EventStatus
}

export interface HistoryEntry { action: string; reason: string | null; by: string; at: string }

export interface ReviewDetail extends Omit<ManagedEvent, 'sales'> {
  organizerEmail: string
  history?: HistoryEntry[]
}

export interface SaleGlance { id: number; name: string; opensAt: string; closesAt: string; sold: number; capacity: number }

export interface AdminSummary {
  inReview: number
  outOfTime: number
  changes: number
  saleNow: SaleGlance | null
  nextSale: SaleGlance | null
  soldToday: number
  revenueToday: string
}

export interface OrganizerRow {
  id: number
  email: string
  displayName: string | null
  lastSeenAt: string | null
  events: Partial<Record<EventStatus, number>>
}

export interface SystemStatus {
  checkedAt: string
  services: { name: string; up: boolean; millis: number }[]
  payments: { inProgress: number; unanswered: number; declinedToday: number; refundedToday: number }
  invariants: { rule: string; broken: number }[]
}

export interface Granted {
  id: number
  email: string
  role: Role
}
