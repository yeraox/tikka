/** One hue per zone, the same on the map, the prices and the summary. */
export const ZONE_TONES = ['brass', 'teal', 'indigo'] as const
export type ZoneTone = (typeof ZONE_TONES)[number]

export const zoneTone = (index: number): ZoneTone => ZONE_TONES[((index % 3) + 3) % 3]

/** "Few left" under 15 % of the capacity. */
export function availabilityLevel(available: number, capacity: number): 'soldOut' | 'few' | 'available' {
  if (available <= 0) return 'soldOut'
  return available / Math.max(1, capacity) < 0.15 ? 'few' : 'available'
}
