import { fromVenueInput, toVenueInput } from '../../lib/venueTime'
import type { MessageKey } from '../../i18n/messages'
import { CATEGORIES, type Category, type EventRequest, type ManagedEvent, type Venue } from '../../api/types'

export interface ZoneDraft { selected: boolean; price: string; capacity: string }

export interface EventDraft {
  name: string
  venueId: string
  category: Category
  startsAt: string
  saleOpensAt: string
  saleClosesAt: string
  purchaseLimit: string
  zones: Record<number, ZoneDraft>
}

export type DraftErrors = Partial<Record<'name' | 'venueId' | 'startsAt' | 'saleOpensAt' | 'saleClosesAt' | 'purchaseLimit' | 'zones' | `zone-${number}`, string>>

/** What the API takes: an amount in euros and cents, and the places of a general zone. */
const PRICE = /^\d{1,8}(\.\d{1,2})?$/
const CAPACITY = /^\d{1,6}$/
const LARGEST_CAPACITY = 100_000
export const LONGEST_NAME = 150

/** An hour not touched in the form goes back as it came: the field has no seconds, and they would be lost. */
const instantOf = (local: string, original?: string) => (original && toVenueInput(original) === local ? original : fromVenueInput(local))

export function emptyDraft(): EventDraft {
  return { name: '', venueId: '', category: 'OTHER', startsAt: '', saleOpensAt: '', saleClosesAt: '', purchaseLimit: '4', zones: {} }
}

export function draftOf(event: ManagedEvent): EventDraft {
  return {
    name: event.name,
    venueId: String(event.venueId),
    category: event.category && CATEGORIES.includes(event.category) ? event.category : 'OTHER',
    startsAt: toVenueInput(event.startsAt),
    saleOpensAt: toVenueInput(event.saleOpensAt),
    saleClosesAt: toVenueInput(event.saleClosesAt),
    purchaseLimit: String(event.purchaseLimit),
    zones: Object.fromEntries(event.zones.map((z) => [z.zoneId, {
      selected: true, price: String(Number(z.price)), capacity: z.capacity === null ? '' : String(z.capacity),
    }])),
  }
}

const HOUR = 3_600_000
const LONGEST_SALE = 2 * HOUR

/** What is wrong with the closing of a sale (SaleCalendar in the backend), as a message key. */
export function closingProblem(opensAt: string, closesAt: string, startsAt: string): MessageKey | null {
  if (!closesAt) return 'org.required'
  const [opens, closes, starts] = [opensAt, closesAt, startsAt].map((value) => (value ? Date.parse(fromVenueInput(value)) : NaN))
  if (closes <= opens) return 'org.closingOrder'
  if (closes > starts - HOUR) return 'org.closingLate'
  return closes - opens > LONGEST_SALE ? 'org.saleTooLong' : null
}

/** Checks the draft the way the API will, so the organizer sees every problem at once. Keys are message keys. */
export function validate(draft: EventDraft, venue: Venue | undefined): DraftErrors {
  const errors: DraftErrors = {}
  if (!draft.name.trim()) errors.name = 'org.required'
  else if (draft.name.trim().length > LONGEST_NAME) errors.name = 'org.nameTooLong'
  if (!draft.venueId) errors.venueId = 'org.required'
  if (!draft.startsAt) errors.startsAt = 'org.required'
  if (!draft.saleOpensAt) errors.saleOpensAt = 'org.required'
  if (draft.startsAt && draft.saleOpensAt && new Date(draft.saleOpensAt) >= new Date(draft.startsAt)) errors.saleOpensAt = 'org.datesOrder'
  const closing = closingProblem(draft.saleOpensAt, draft.saleClosesAt, draft.startsAt)
  if (closing) errors.saleClosesAt = closing
  const limit = Number(draft.purchaseLimit)
  if (!Number.isInteger(limit) || limit < 1 || limit > 10) errors.purchaseLimit = 'org.limitRange'
  if (venue) {
    const chosen = venue.zones.filter((z) => draft.zones[z.id]?.selected)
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
    startsAt: instantOf(draft.startsAt, original?.startsAt),
    saleOpensAt: instantOf(draft.saleOpensAt, original?.saleOpensAt),
    saleClosesAt: instantOf(draft.saleClosesAt, original?.saleClosesAt),
    zones: venue.zones.filter((z) => draft.zones[z.id]?.selected).map((z) => ({
      zoneId: z.id,
      price: Number(draft.zones[z.id].price).toFixed(2),
      capacity: z.type === 'GENERAL' ? Number(draft.zones[z.id].capacity) : null,
    })),
  }
}
