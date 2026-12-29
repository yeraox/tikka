import type { Lang } from '../i18n/messages'

export const TIME_ZONE = 'Europe/Madrid'
const LOCALE: Record<Lang, string> = { es: 'es-ES', en: 'en-GB' }

/** A price in euros as each language writes it. Accepts the API's decimal strings. */
export function formatPrice(amount: string | number, lang: Lang): string {
  return new Intl.NumberFormat(LOCALE[lang], { style: 'currency', currency: 'EUR' }).format(Number(amount))
}

function parts(iso: string, lang: Lang, options: Intl.DateTimeFormatOptions) {
  const list = new Intl.DateTimeFormat(LOCALE[lang], { timeZone: TIME_ZONE, ...options }).formatToParts(new Date(iso))
  return (type: Intl.DateTimeFormatPartTypes) => list.find((p) => p.type === type)?.value.replace('.', '') ?? ''
}

/** "sáb 13 feb · 21:00": the date of an event in the venue's time zone. */
export function formatEventDate(iso: string, lang: Lang): string {
  const p = parts(iso, lang, { weekday: 'short', day: 'numeric', month: 'short', hour: '2-digit', minute: '2-digit', hourCycle: 'h23' })
  return `${p('weekday')} ${p('day')} ${p('month')} · ${p('hour')}:${p('minute')}`
}

/** "13 feb · 21:00" without the weekday, for dense tables. */
export function formatShortDate(iso: string, lang: Lang): string {
  const p = parts(iso, lang, { day: 'numeric', month: 'short', hour: '2-digit', minute: '2-digit', hourCycle: 'h23' })
  return `${p('day')} ${p('month')} · ${p('hour')}:${p('minute')}`
}

/** Day number and short month for the date block of a ticket card. */
export function dateBlock(iso: string, lang: Lang): { day: string; month: string } {
  const p = parts(iso, lang, { day: '2-digit', month: 'short' })
  return { day: p('day'), month: p('month').toUpperCase() }
}

/** The time of day only, "21:00". */
export function formatTime(iso: string, lang: Lang): string {
  const p = parts(iso, lang, { hour: '2-digit', minute: '2-digit', hourCycle: 'h23' })
  return `${p('hour')}:${p('minute')}`
}

/** "2 h 30 min", "45 min": how long an event lasts. */
export function durationText(minutes: number): string {
  const [hours, rest] = [Math.floor(minutes / 60), minutes % 60]
  return [hours && `${hours} h`, rest && `${rest} min`].filter(Boolean).join(' ')
}
