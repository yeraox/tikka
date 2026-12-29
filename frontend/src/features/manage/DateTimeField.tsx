import { useId, useState } from 'react'
import { organizer } from '../../api/endpoints'
import type { Occupancy } from '../../api/types'
import { useI18n } from '../../app/I18nProvider'
import { Icon } from '../../components/Icon'
import { Loading } from '../../components/StateMessage'
import { useNow } from '../../hooks/useNow'
import { useQuery } from '../../hooks/useQuery'
import { fromVenueInput, toVenueInput } from '../../lib/venueTime'

const MINUTE = 60_000
/** Between two sales, and between two events in a venue (SaleCalendar in the backend). */
const BETWEEN_SALES = 30 * MINUTE
const VENUE_MARGIN = 120 * MINUTE
const SUGGESTED = ['10:00', '12:00', '17:00', '19:00', '20:30']
const SLOTS = Array.from({ length: 48 }, (_, i) => `${String(Math.floor(i / 2)).padStart(2, '0')}:${i % 2 ? '30' : '00'}`)

const two = (n: number) => String(n).padStart(2, '0')
/** Days without hours nor zones: plain calendar arithmetic, in UTC. */
const monthOf = (day: string) => day.slice(0, 7)
const moveMonth = (month: string, by: number) => {
  const [y, m] = month.split('-').map(Number)
  const moved = new Date(Date.UTC(y, m - 1 + by, 1))
  return `${moved.getUTCFullYear()}-${two(moved.getUTCMonth() + 1)}`
}
const daysOf = (month: string) => {
  const [y, m] = month.split('-').map(Number)
  const count = new Date(Date.UTC(y, m, 0)).getUTCDate()
  const blanks = (new Date(Date.UTC(y, m - 1, 1)).getUTCDay() + 6) % 7
  return { blanks, days: Array.from({ length: count }, (_, i) => `${month}-${two(i + 1)}`) }
}

export type Taking =
  /** The opening of a sale: only one at a time in the whole site. */
  | { what: 'sale' }
  /** An event in a venue, for as long as it lasts. */
  | { what: 'venue'; venueId?: number; minutes: number }

function isTaken(slot: number, taking: Taking, busy: Occupancy): boolean {
  if (taking.what === 'sale') {
    return busy.sales.some((s) => slot < Date.parse(s.endsAt) + BETWEEN_SALES && slot + BETWEEN_SALES > Date.parse(s.startsAt) - BETWEEN_SALES)
  }
  const end = slot + taking.minutes * MINUTE
  return busy.venue.some((v) => slot < Date.parse(v.endsAt) + VENUE_MARGIN && end > Date.parse(v.startsAt) - VENUE_MARGIN)
}

/** The first hours of today have passed: the list starts at the first one that can be chosen. */
function showFirstFree(list: HTMLDivElement | null) {
  const first = list?.querySelector<HTMLButtonElement>('button:enabled')
  if (list && first) list.scrollTop = first.offsetTop - list.offsetTop
}

/** The day and the hour, by hand or on a calendar that knows which hours are taken. */
export function DateTimeField({ id, label, value, onChange, onPick, taking, except, error, hint, action }: {
  id: string; label: string; value: string; onChange: (value: string) => void
  /** Chosen on the calendar, with what is taken around: to propose the hour that goes with it. */
  onPick?: (value: string, busy: Occupancy) => void
  taking: Taking; except?: number; error?: string; hint?: string; action?: React.ReactNode
}) {
  const { t } = useI18n()
  const [open, setOpen] = useState(false)
  return (
    <div className="field">
      <label htmlFor={id}>{label}</label>
      <div className="date-field">
        <input id={id} type="datetime-local" value={value} onChange={(e) => onChange(e.target.value)} aria-invalid={!!error}
          aria-describedby={error ? `${id}-error` : hint ? `${id}-hint` : undefined} />
        <button type="button" className="icon-btn" aria-label={t('calendar.open', { field: label })} aria-expanded={open} onClick={() => setOpen((o) => !o)}>
          <Icon name="calendar" />
        </button>
        {action}
      </div>
      {open && (
        <CalendarPanel value={value} taking={taking} except={except}
          onPick={(picked, busy) => { onChange(picked); onPick?.(picked, busy) }} />
      )}
      {hint && <p id={`${id}-hint`} className="hint">{hint}</p>}
      {error && <p id={`${id}-error`} className="field__error"><Icon name="alert" size={16} />{error}</p>}
    </div>
  )
}

function CalendarPanel({ value, taking, except, onPick }: { value: string; taking: Taking; except?: number; onPick: (value: string, busy: Occupancy) => void }) {
  const { t, lang } = useI18n()
  const title = useId()
  const now = useNow(60_000)
  const today = toVenueInput(new Date(now).toISOString()).slice(0, 10)
  const [day, setDay] = useState(value ? value.slice(0, 10) : today)
  const [month, setMonth] = useState(monthOf(day))
  const venueId = taking.what === 'venue' ? taking.venueId : undefined
  const busy = useQuery((signal) => organizer.calendar(fromVenueInput(`${month}-01T00:00`), fromVenueInput(`${moveMonth(month, 1)}-02T00:00`), venueId, except, signal),
    [month, venueId, except])
  const names = new Intl.DateTimeFormat(lang === 'es' ? 'es-ES' : 'en-GB', { timeZone: 'UTC', weekday: 'narrow' })
  const long = new Intl.DateTimeFormat(lang === 'es' ? 'es-ES' : 'en-GB', { timeZone: 'UTC', weekday: 'long', day: 'numeric', month: 'long' })
  const heading = new Intl.DateTimeFormat(lang === 'es' ? 'es-ES' : 'en-GB', { timeZone: 'UTC', month: 'long', year: 'numeric' })
  const { blanks, days } = daysOf(month)
  const free = (time: string) => {
    const slot = Date.parse(fromVenueInput(`${day}T${time}`))
    return { past: slot <= now, taken: busy.data !== undefined && isTaken(slot, taking, busy.data) }
  }
  const suggested = SUGGESTED.filter((time) => { const { past, taken } = free(time); return !past && !taken }).slice(0, 3)
  const hour = (time: string) => {
    const { past, taken } = free(time)
    return (
      <button key={time} type="button" className="calendar__hour" disabled={past || taken || !busy.data} aria-pressed={value === `${day}T${time}`}
        aria-label={taken ? t('calendar.taken', { time }) : time} onClick={() => busy.data && onPick(`${day}T${time}`, busy.data)}>
        {time}
      </button>
    )
  }
  return (
    <div className="calendar" role="group" aria-labelledby={title}>
      <div className="calendar__head">
        <button type="button" className="icon-btn" aria-label={t('calendar.previous')} disabled={month <= monthOf(today)} onClick={() => setMonth(moveMonth(month, -1))}><Icon name="back" /></button>
        <p id={title} className="b" aria-live="polite">{heading.format(new Date(`${month}-01T00:00Z`))}</p>
        <button type="button" className="icon-btn" aria-label={t('calendar.next')} onClick={() => setMonth(moveMonth(month, 1))}><Icon name="chevron" /></button>
      </div>
      <div className="calendar__days">
        {[1, 2, 3, 4, 5, 6, 7].map((d) => <span key={d} className="calendar__weekday" aria-hidden="true">{names.format(new Date(Date.UTC(2024, 0, d)))}</span>)}
        {Array.from({ length: blanks }, (_, i) => <span key={`b${i}`} />)}
        {days.map((d) => (
          <button key={d} type="button" className="calendar__day" aria-label={long.format(new Date(`${d}T00:00Z`))} aria-pressed={d === day}
            disabled={d < today} onClick={() => setDay(d)}>{Number(d.slice(8))}</button>
        ))}
      </div>
      {busy.status === 'error' && <p className="field__error" role="alert"><Icon name="alert" size={16} />{t('code.GENERIC')}</p>}
      {!busy.data && busy.status === 'loading' && <Loading />}
      {suggested.length > 0 && busy.data && (
        <p className="calendar__suggested">
          <span className="hint">{t('calendar.suggested')}</span>
          {suggested.map((time) => (
            <button key={time} type="button" className="chip" aria-label={t('calendar.suggestedHour', { time })} onClick={() => onPick(`${day}T${time}`, busy.data!)}>{time}</button>
          ))}
        </p>
      )}
      <div ref={showFirstFree} className="calendar__hours" role="group" aria-label={t('calendar.hours')}>{SLOTS.map(hour)}</div>
      <p className="hint">{t(taking.what === 'sale' ? 'calendar.saleHint' : 'calendar.venueHint')}</p>
    </div>
  )
}

/** The closing that goes with an opening: as late as allowed without reaching the next sale nor the event. */
export function proposedClosing(opens: string, longest: number, starts: string, busy: Occupancy): string {
  const opening = Date.parse(fromVenueInput(opens))
  const next = busy.sales.map((s) => Date.parse(s.startsAt) - BETWEEN_SALES).filter((s) => s > opening)
  const event = starts ? Date.parse(fromVenueInput(starts)) - 60 * MINUTE : Infinity
  const latest = Math.min(opening + longest, event > opening ? event : Infinity, ...next)
  return toVenueInput(new Date(latest).toISOString())
}
