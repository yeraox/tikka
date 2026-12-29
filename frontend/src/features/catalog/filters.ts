import { CATEGORIES, VENUE_TYPES, type Category, type EventCard, type VenueType } from '../../api/types'
import { toVenueInput } from '../../lib/venueTime'

export const STATES = ['venta', 'pronto'] as const
export const ORDERS = ['fecha', 'precio', 'apertura'] as const

/** What is asked of the catalogue. It all lives in the address, so it is still there on coming back or when shared. */
export interface Filters {
  text: string
  category: Category | null
  venue: VenueType | null
  state: (typeof STATES)[number] | null
  from: string | null
  to: string | null
  price: number | null
  order: (typeof ORDERS)[number]
}

/** The address can be written by hand: what makes no sense is left out. */
export function filtersOf(params: URLSearchParams): Filters {
  const one = <T extends string>(key: string, options: readonly T[]) => options.find((o) => o === params.get(key)) ?? null
  const day = (key: string) => (/^\d{4}-\d{2}-\d{2}$/.test(params.get(key) ?? '') ? params.get(key) : null)
  const price = Number(params.get('precio'))
  return {
    text: params.get('buscar') ?? '', category: one('categoria', CATEGORIES), venue: one('recinto', VENUE_TYPES), state: one('estado', STATES),
    from: day('desde'), to: day('hasta'), price: Number.isFinite(price) && price > 0 ? price : null, order: one('orden', ORDERS) ?? 'fecha',
  }
}

/** Without capitals or accents: "jardin" finds "El jardín de las luces". */
export const plain = (text: string) => text.normalize('NFD').replace(/\p{M}/gu, '').toLowerCase()

/** The day of an event at its venue. */
const dayOf = (iso: string) => toVenueInput(iso).slice(0, 10)

export function choose(cards: EventCard[], { text, category, venue, state, from, to, price, order }: Filters): EventCard[] {
  const wanted = plain(text.trim())
  const found = cards.filter((c) =>
    (!wanted || plain(c.name).includes(wanted) || plain(c.venue.name).includes(wanted))
    && (!category || (c.category ?? 'OTHER') === category)
    && (!venue || c.venue.type === venue)
    && (!state || c.saleState === (state === 'venta' ? 'ON_SALE' : 'NOT_YET'))
    // An event with several dates is in as long as one of them can be.
    && (!from || dayOf(c.lastStartsAt ?? c.startsAt) >= from)
    && (!to || dayOf(c.startsAt) <= to)
    && (!price || (c.minPrice !== null && c.minPrice <= price)))
  if (order === 'precio') return found.sort((a, b) => (a.minPrice ?? Infinity) - (b.minPrice ?? Infinity))
  if (order === 'apertura') return found.sort((a, b) => Date.parse(a.saleOpensAt) - Date.parse(b.saleOpensAt))
  return found
}
