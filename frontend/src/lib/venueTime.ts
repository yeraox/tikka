import { TIME_ZONE } from './format'

/** The hours of an event are those of its venue, as everywhere else on the site, whatever zone the device is in. */
const FIELDS = new Intl.DateTimeFormat('en-GB', {
  timeZone: TIME_ZONE, year: 'numeric', month: '2-digit', day: '2-digit', hour: '2-digit', minute: '2-digit', hourCycle: 'h23',
})

/** ISO instant → value of a datetime-local input. */
export function toVenueInput(iso: string): string {
  const parts = Object.fromEntries(FIELDS.formatToParts(new Date(iso)).map((p) => [p.type, p.value]))
  return `${parts.year.padStart(4, '0')}-${parts.month}-${parts.day}T${parts.hour}:${parts.minute}`
}

/** Value of a datetime-local input → ISO instant. */
export function fromVenueInput(local: string): string {
  const asUtc = Date.parse(`${local}Z`)
  const offsetAt = (instant: number) => Date.parse(`${toVenueInput(new Date(instant).toISOString())}Z`) - Math.floor(instant / 60_000) * 60_000
  // The offset of a nearby instant may be the one of the other side of a clock change: corrected with a second look.
  const guess = asUtc - offsetAt(asUtc)
  return new Date(asUtc - offsetAt(guess)).toISOString()
}
