import type { Availability, Zone } from '../api/types'

/** One hue per price band, the same on the plan, the prices and the summary: the dearest first. */
export const ZONE_TONES = ['brass', 'teal', 'indigo'] as const
export type ZoneTone = (typeof ZONE_TONES)[number]

/** "Few left" under 15 % of the capacity. */
export function availabilityLevel(available: number, capacity: number): 'soldOut' | 'few' | 'available' {
  if (available <= 0) return 'soldOut'
  return available / Math.max(1, capacity) < 0.15 ? 'few' : 'available'
}

export interface PriceBand { tone: ZoneTone; min: number; max: number }

/** Splits the prices of an event in up to three bands, dearest first. */
export function priceBands(zones: Pick<Zone, 'price'>[]): PriceBand[] {
  const prices = [...new Set(zones.map((z) => Number(z.price)))].sort((a, b) => b - a)
  const bands = Math.min(ZONE_TONES.length, prices.length)
  return Array.from({ length: bands }, (_, i) => {
    const own = prices.filter((_price, rank) => Math.floor((rank * bands) / prices.length) === i)
    return { tone: ZONE_TONES[i], min: own.at(-1)!, max: own[0] }
  })
}

export const toneOf = (bands: PriceBand[], price: number | string): ZoneTone =>
  bands.find((b) => Number(price) >= b.min)?.tone ?? 'indigo'

/** "Grada Baja 101" is a section of "Grada Baja". */
export const standOf = (zoneName: string) => zoneName.replace(/ \d+$/, '')

export interface ZoneGroup {
  name: string
  type: Zone['type']
  /** How many zones it sums up. */
  count: number
  min: number
  max: number
  available: number
  capacity: number
}

/** The sections of a stand are read as one line. */
export function zoneGroups(zones: Zone[], availability: Availability[] = []): ZoneGroup[] {
  const groups = new Map<string, ZoneGroup>()
  zones.forEach((zone, i) => {
    const name = standOf(zone.name)
    const price = Number(zone.price)
    const group = groups.get(name) ?? { name, type: zone.type, count: 0, min: price, max: price, available: 0, capacity: 0 }
    group.count += 1
    group.min = Math.min(group.min, price)
    group.max = Math.max(group.max, price)
    group.available += availability[i]?.available ?? 0
    group.capacity += availability[i]?.capacity ?? 0
    groups.set(name, group)
  })
  return [...groups.values()].map((g) => (g.count === 1 ? { ...g, name: zones.find((z) => standOf(z.name) === g.name)!.name } : g))
}

/** "Grada Baja 101, 106–108": sections of one stand on one line. */
export function sectionsLabel(names: string[]): string {
  const numbers = names.map((name) => / (\d+)$/.exec(name)?.[1]).filter((n) => n !== undefined).map(Number).sort((a, b) => a - b)
  if (numbers.length === 0) return names[0]
  const ranges: [number, number][] = []
  for (const n of numbers) {
    const last = ranges.at(-1)
    if (last && n === last[1] + 1) last[1] = n
    else ranges.push([n, n])
  }
  return `${standOf(names[0])} ${ranges.map(([from, to]) => (from === to ? from : `${from}–${to}`)).join(', ')}`
}
