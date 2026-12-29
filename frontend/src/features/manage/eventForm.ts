import { sellsTheFloor } from '../../lib/venuePlans'
import { fromVenueInput, toVenueInput } from '../../lib/venueTime'
import type { MessageKey } from '../../i18n/messages'
import { CATEGORIES, type Category, type EventRequest, type ManagedEvent, type Venue } from '../../api/types'

export interface ZoneDraft { selected: boolean; price: string; capacity: string }

export interface EventDraft {
  name: string
  venueId: string
  category: Category
  /** Code in the gallery; null is the first one of the category. */
  cover: string | null
  startsAt: string
  /** The other dates of the same event. */
  otherDates: string[]
  durationMinutes: string
  saleOpensAt: string
  saleClosesAt: string
  purchaseLimit: string
  zones: Record<number, ZoneDraft>
}

export type DraftErrors = Partial<Record<'name' | 'venueId' | 'startsAt' | 'otherDates' | 'durationMinutes' | 'saleOpensAt' | 'saleClosesAt' | 'purchaseLimit' | 'zones' | `zone-${number}`, string>>

/** What the API takes: an amount in euros and cents, and the places of a general zone. */
const PRICE = /^\d{1,8}(\.\d{1,2})?$/
export const isPrice = (value: string) => PRICE.test(value.trim()) && Number(value) > 0
const CAPACITY = /^\d{1,6}$/
const LARGEST_CAPACITY = 100_000
export const LONGEST_NAME = 150

/** An hour not touched in the form goes back as it came: the field has no seconds, and they would be lost. */
const instantOf = (local: string, original?: string) => (original && toVenueInput(original) === local ? original : fromVenueInput(local))

export function emptyDraft(): EventDraft {
  return { name: '', venueId: '', category: 'OTHER', cover: null, startsAt: '', otherDates: [], durationMinutes: '120', saleOpensAt: '', saleClosesAt: '', purchaseLimit: '4', zones: {} }
}

export function draftOf(event: ManagedEvent): EventDraft {
  return {
    name: event.name,
    venueId: String(event.venueId),
    category: event.category && CATEGORIES.includes(event.category) ? event.category : 'OTHER',
    cover: event.cover ?? null,
    startsAt: toVenueInput(event.startsAt),
    otherDates: (event.functions ?? []).filter((f) => f.id !== event.id).map((f) => toVenueInput(f.startsAt)),
    durationMinutes: String(event.durationMinutes ?? 120),
    saleOpensAt: toVenueInput(event.saleOpensAt),
    saleClosesAt: toVenueInput(event.saleClosesAt),
    purchaseLimit: String(event.purchaseLimit),
    zones: Object.fromEntries(event.zones.map((z) => [z.zoneId, {
      selected: true, price: String(Number(z.price)), capacity: z.capacity === null ? '' : String(z.capacity),
    }])),
  }
}

const HOUR = 3_600_000
const HALF = HOUR / 2
export const MOST_DATES = 10
const DURATION = { min: 15, max: 1440 }

/** Two hours, and half an hour more for every other date, up to four (SaleCalendar in the backend). */
export const longestSale = (dates: number) => Math.min(4 * HOUR, 2 * HOUR + (dates - 1) * HALF)

/** What a venue can host; all of it if it does not say. */
export const categoriesOf = (venue: Venue | undefined) => CATEGORIES.filter((c) => !venue?.categories || venue.categories.includes(c))

/** The zones that can be sold in an event of that category. */
export const zonesFor = (venue: Venue, category: Category) => venue.zones.filter((z) => z.type === 'SEATED' || sellsTheFloor(venue.type, category))

/** The first date of the event: the sale has to be over by then. */
export const firstDate = (draft: EventDraft) => [draft.startsAt, ...draft.otherDates].filter(Boolean).sort()[0] ?? ''

function datesProblem(draft: EventDraft): MessageKey | null {
  if (draft.otherDates.some((date) => !date)) return 'org.required'
  const starts = [draft.startsAt, ...draft.otherDates].filter(Boolean).map((d) => Date.parse(fromVenueInput(d))).sort((a, b) => a - b)
  const apart = Number(draft.durationMinutes) * 60_000 + HALF
  return starts.some((start, i) => i > 0 && start < starts[i - 1] + apart) ? 'org.datesTooClose' : null
}

/** What is wrong with the closing of a sale (SaleCalendar in the backend), as a message key. */
export function closingProblem(opensAt: string, closesAt: string, startsAt: string, dates = 1): MessageKey | null {
  if (!closesAt) return 'org.required'
  const [opens, closes, starts] = [opensAt, closesAt, startsAt].map((value) => (value ? Date.parse(fromVenueInput(value)) : NaN))
  if (closes <= opens) return 'org.closingOrder'
  if (closes > starts - HOUR) return 'org.closingLate'
  return closes - opens > longestSale(dates) ? (dates > 1 ? 'org.saleTooLongDates' : 'org.saleTooLong') : null
}

/** Checks the draft the way the API will, so the organizer sees every problem at once. Keys are message keys. */
export function validate(draft: EventDraft, venue: Venue | undefined): DraftErrors {
  const errors: DraftErrors = {}
  if (!draft.name.trim()) errors.name = 'org.required'
  else if (draft.name.trim().length > LONGEST_NAME) errors.name = 'org.nameTooLong'
  if (!draft.venueId) errors.venueId = 'org.required'
  if (!draft.startsAt) errors.startsAt = 'org.required'
  if (!draft.saleOpensAt) errors.saleOpensAt = 'org.required'
  const starts = firstDate(draft)
  const duration = Number(draft.durationMinutes)
  if (!Number.isInteger(duration) || duration < DURATION.min || duration > DURATION.max) errors.durationMinutes = 'org.durationRange'
  const dates = datesProblem(draft)
  if (dates) errors.otherDates = dates
  if (starts && draft.saleOpensAt && draft.saleOpensAt >= starts) errors.saleOpensAt = 'org.datesOrder'
  const closing = closingProblem(draft.saleOpensAt, draft.saleClosesAt, starts, draft.otherDates.length + 1)
  if (closing) errors.saleClosesAt = closing
  const limit = Number(draft.purchaseLimit)
  if (!Number.isInteger(limit) || limit < 1 || limit > 10) errors.purchaseLimit = 'org.limitRange'
  if (venue) {
    const chosen = zonesFor(venue, draft.category).filter((z) => draft.zones[z.id]?.selected)
    if (chosen.length === 0) errors.zones = 'org.atLeastOneZone'
    for (const zone of chosen) {
      const value = draft.zones[zone.id]
      const [price, capacity] = [value.price.trim(), value.capacity.trim()]
      if (!price) errors[`zone-${zone.id}`] = 'org.required'
      else if (!PRICE.test(price) || Number(price) === 0) errors[`zone-${zone.id}`] = 'org.priceFormat'
      else if (zone.type === 'GENERAL' && !capacity) errors[`zone-${zone.id}`] = 'org.capacityRequired'
      else if (zone.type === 'GENERAL' && !(CAPACITY.test(capacity) && Number(capacity) > 0 && Number(capacity) <= LARGEST_CAPACITY)) {
        errors[`zone-${zone.id}`] = 'org.capacityRange'
      }
    }
  }
  return errors
}

export function requestOf(draft: EventDraft, venue: Venue, original?: ManagedEvent): EventRequest {
  return {
    venueId: venue.id,
    name: draft.name.trim(),
    category: draft.category,
    purchaseLimit: Number(draft.purchaseLimit),
    cover: draft.cover,
    durationMinutes: Number(draft.durationMinutes),
    startsAt: instantOf(draft.startsAt, original?.startsAt),
    otherDates: draft.otherDates.map((date) => instantOf(date, original?.functions?.find((f) => toVenueInput(f.startsAt) === date)?.startsAt)),
    saleOpensAt: instantOf(draft.saleOpensAt, original?.saleOpensAt),
    saleClosesAt: instantOf(draft.saleClosesAt, original?.saleClosesAt),
    zones: zonesFor(venue, draft.category).filter((z) => draft.zones[z.id]?.selected).map((z) => ({
      zoneId: z.id,
      price: Number(draft.zones[z.id].price).toFixed(2),
      capacity: z.type === 'GENERAL' ? Number(draft.zones[z.id].capacity) : null,
    })),
  }
}
