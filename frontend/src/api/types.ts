/** Shapes of the backend answers (records in com.tikka.*). */
export type Role = 'BUYER' | 'ORGANIZER' | 'ADMIN'
export type Category = 'MUSIC' | 'THEATRE' | 'DANCE' | 'SPORT' | 'OTHER'
export const CATEGORIES: Category[] = ['MUSIC', 'THEATRE', 'DANCE', 'SPORT', 'OTHER']

export interface Account {
  id: number
  email: string
  role: Role
}

export interface EventSummary {
  id: number
  name: string
  startsAt: string
  saleOpensAt: string
  saleClosesAt: string
  /** Added in phase 10; older backends omit it (treated as OTHER). */
  category?: Category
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
}

export const DEFAULT_PURCHASE_LIMIT = 4

export type SaleState = 'ON_SALE' | 'NOT_YET' | 'SOLD_OUT' | 'CLOSED'

/** One card of the catalogue: GET /api/events. */
export interface EventCard extends EventSummary {
  venue: VenueRef
  minPrice: number | null
  saleState: SaleState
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

export type EventStatus = 'DRAFT' | 'IN_REVIEW' | 'APPROVED' | 'REJECTED'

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
  zones: ManagedZone[]
}

export interface Venue {
  id: number
  name: string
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

export interface ReviewDetail extends Omit<ManagedEvent, 'category' | 'sales'> {
  organizerEmail: string
}

export interface Granted {
  id: number
  email: string
  role: Role
}
