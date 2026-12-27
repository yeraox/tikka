import { CATEGORIES, type Category, type EventRequest, type ManagedEvent, type Venue } from '../../api/types'

export interface ZoneDraft { selected: boolean; price: string; capacity: string }

export interface EventDraft {
  name: string
  venueId: string
  category: Category
  startsAt: string
  saleOpensAt: string
  purchaseLimit: string
  zones: Record<number, ZoneDraft>
}

export type DraftErrors = Partial<Record<'name' | 'venueId' | 'startsAt' | 'saleOpensAt' | 'zones' | `zone-${number}`, string>>

/** ISO instant → value of a datetime-local input, in the browser's time zone. */
export function toLocalInput(iso: string): string {
  const date = new Date(iso)
  const pad = (n: number) => String(n).padStart(2, '0')
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}T${pad(date.getHours())}:${pad(date.getMinutes())}`
}

export function emptyDraft(): EventDraft {
  return { name: '', venueId: '', category: 'OTHER', startsAt: '', saleOpensAt: '', purchaseLimit: '4', zones: {} }
}

export function draftOf(event: ManagedEvent): EventDraft {
  return {
    name: event.name,
    venueId: String(event.venueId),
    category: event.category && CATEGORIES.includes(event.category) ? event.category : 'OTHER',
    startsAt: toLocalInput(event.startsAt),
    saleOpensAt: toLocalInput(event.saleOpensAt),
    purchaseLimit: String(event.purchaseLimit),
    zones: Object.fromEntries(event.zones.map((z) => [z.zoneId, {
      selected: true, price: String(Number(z.price)), capacity: z.capacity === null ? '' : String(z.capacity),
    }])),
  }
}

/** Checks the draft the way the API will, so the organizer sees every problem at once. Keys are message keys. */
export function validate(draft: EventDraft, venue: Venue | undefined): DraftErrors {
  const errors: DraftErrors = {}
  if (!draft.name.trim()) errors.name = 'org.required'
  if (!draft.venueId) errors.venueId = 'org.required'
  if (!draft.startsAt) errors.startsAt = 'org.required'
  if (!draft.saleOpensAt) errors.saleOpensAt = 'org.required'
  if (draft.startsAt && draft.saleOpensAt && new Date(draft.saleOpensAt) >= new Date(draft.startsAt)) errors.saleOpensAt = 'org.datesOrder'
  if (venue) {
    const chosen = venue.zones.filter((z) => draft.zones[z.id]?.selected)
    if (chosen.length === 0) errors.zones = 'org.atLeastOneZone'
    for (const zone of chosen) {
      const value = draft.zones[zone.id]
      if (!(Number(value.price) > 0)) errors[`zone-${zone.id}`] = 'org.required'
      else if (zone.type === 'GENERAL' && !(Number(value.capacity) > 0)) errors[`zone-${zone.id}`] = 'org.capacityRequired'
    }
  }
  return errors
}

export function requestOf(draft: EventDraft, venue: Venue): EventRequest {
  return {
    venueId: venue.id,
    name: draft.name.trim(),
    category: draft.category,
    purchaseLimit: Number(draft.purchaseLimit),
    startsAt: new Date(draft.startsAt).toISOString(),
    saleOpensAt: new Date(draft.saleOpensAt).toISOString(),
    zones: venue.zones.filter((z) => draft.zones[z.id]?.selected).map((z) => ({
      zoneId: z.id,
      price: Number(draft.zones[z.id].price).toFixed(2),
      capacity: z.type === 'GENERAL' ? Number(draft.zones[z.id].capacity) : null,
    })),
  }
}
