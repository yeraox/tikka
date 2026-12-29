import { useParams } from 'react-router'
import { ApiError } from '../api/client'
import { catalog, orders } from '../api/endpoints'
import { useI18n } from '../app/I18nProvider'
import { BackLink } from '../components/BackLink'
import { Button, ButtonLink } from '../components/Button'
import { Icon } from '../components/Icon'
import { QrCode } from '../components/QrCode'
import { ErrorState, Loading } from '../components/StateMessage'
import { ZoneSeats } from '../features/seats/ZoneSeats'
import { purchaseSummary, ticketPlace } from '../features/tickets/ticketText'
import { useDocumentTitle } from '../hooks/useDocumentTitle'
import { useNow } from '../hooks/useNow'
import { useQuery } from '../hooks/useQuery'
import { canChangeDate } from '../lib/countdown'
import { calendarFile, fileName } from '../lib/calendarFile'

/** Every ticket of a purchase at once, to show at the door, with the seats on the plan. */
export default function PurchasePage() {
  const { orderId = '' } = useParams()
  const { t, date, error } = useI18n()
  const now = useNow(60_000)
  const query = useQuery(async (signal) => (await orders.tickets(signal)).filter((ticket) => ticket.orderId === orderId), [orderId])
  const first = query.data?.[0]
  const seated = first?.seatId != null && first.zoneId !== undefined
  // The codes are what matters at the door: they do not wait for the plan nor depend on it.
  const seats = useQuery((signal) => (seated ? catalog.seats(first.eventId, first.zoneId!, signal) : Promise.resolve([])), [first?.eventId, first?.zoneId, seated])
  const event = useQuery((signal) => (first ? catalog.event(first.eventId, signal).catch((e: unknown) => {
    if (e instanceof ApiError) return null
    throw e
  }) : Promise.resolve(null)), [first?.eventId])
  useDocumentTitle(first?.eventName)

  if (query.status === 'error') return <ErrorState message={error(query.error.code)} onRetry={query.reload} />
  if (!query.data) return <Loading />
  if (!first) return <ErrorState message={t('tickets.notFound')} />

  const tickets = query.data
  const ahead = (iso: string) => canChangeDate(iso, now)
  const canChange = ahead(first.startsAt) && (event.data?.functions ?? []).some((f) => f.id !== first.eventId && ahead(f.startsAt))
  const file = calendarFile({
    id: orderId, name: first.eventName, startsAt: first.startsAt, durationMinutes: first.durationMinutes ?? 120, venue: first.venueName ?? '',
    details: purchaseSummary(tickets, t),
  })
  return (
    <section className="page page--wide purchase-page">
      <BackLink to="/entradas" />
      <header>
        <h1 className="page__title">{first.eventName}</h1>
        <p className="muted">{date(first.startsAt)}{first.venueName && ` · ${first.venueName}`}</p>
        <p className="b">{purchaseSummary(tickets, t)}</p>
      </header>
      <div className="form__actions no-print">
        <a className="btn btn--secondary btn--sm" href={`data:text/calendar;charset=utf-8,${encodeURIComponent(file)}`} download={`${fileName(first.eventName)}.ics`}>
          <Icon name="calendar" size={18} />{t('tickets.toCalendar')}
        </a>
        <Button variant="secondary" size="sm" onClick={() => window.print()}><Icon name="print" size={18} />{t('tickets.print')}</Button>
        {canChange && <ButtonLink to={`/entradas/compra/${orderId}/cambiar`} variant="secondary" size="sm"><Icon name="refresh" size={18} />{t('tickets.changeDate')}</ButtonLink>}
      </div>
      <ul className="codes">
        {tickets.map((ticket) => (
          <li key={ticket.code} className="card codes__one">
            <p className="b">{ticketPlace(ticket, t)}</p>
            <QrCode value={ticket.code} label={`${t('tickets.code')} ${ticket.code}`} />
            <p className="code code--large">{ticket.code}</p>
          </li>
        ))}
      </ul>
      {seated && seats.data && seats.data.length > 0 && (
        <section className="no-print">
          <h2 className="h3">{t('tickets.where')}</h2>
          <ZoneSeats venueType={first.venueType} category={first.category} zoneNames={event.data?.zones.map((z) => z.name) ?? [first.zoneName]} zoneName={first.zoneName} seats={seats.data}
            selected={tickets.map((x) => x.seatId).filter((id) => id != null)} />
        </section>
      )}
    </section>
  )
}
