const stamp = (time: number) => `${new Date(time).toISOString().slice(0, 19).replace(/[-:]/g, '')}Z`
const escaped = (text: string) => text.replace(/[\\;,]/g, (c) => `\\${c}`).replace(/\r?\n/g, '\\n')

/** Lines of at most 75 bytes: the rest goes on in the next one, after a space (RFC 5545, 3.1). */
function fold(line: string): string {
  const bytes = new TextEncoder()
  const lines: string[] = []
  let current = ''
  for (const char of line) {
    if (bytes.encode(current + char).length > (lines.length ? 74 : 75)) {
      lines.push(current)
      current = ''
    }
    current += char
  }
  return [...lines, current].join('\r\n ')
}

export interface CalendarEvent { id: string; name: string; startsAt: string; durationMinutes: number; venue: string; details: string }

/** An iCalendar file that any calendar opens. Hours in UTC: each device shows them in its own zone. */
export function calendarFile({ id, name, startsAt, durationMinutes, venue, details }: CalendarEvent): string {
  const start = Date.parse(startsAt)
  return [
    'BEGIN:VCALENDAR', 'VERSION:2.0', 'PRODID:-//Tikka//ES', 'BEGIN:VEVENT', `UID:${id}@tikka`, `DTSTAMP:${stamp(Date.now())}`,
    `DTSTART:${stamp(start)}`, `DTEND:${stamp(start + durationMinutes * 60_000)}`, `SUMMARY:${escaped(name)}`,
    `LOCATION:${escaped(venue)}`, `DESCRIPTION:${escaped(details)}`, 'END:VEVENT', 'END:VCALENDAR', '',
  ].map(fold).join('\r\n')
}

/** "Noches de Cámara" → "noches-de-camara". */
export const fileName = (name: string) =>
  name.normalize('NFD').replace(/\p{M}/gu, '').toLowerCase().replace(/[^a-z0-9]+/g, '-').replace(/^-|-$/g, '') || 'evento'
