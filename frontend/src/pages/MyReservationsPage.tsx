import { useId } from 'react'
import { useI18n } from '../app/I18nProvider'
import { ButtonLink } from '../components/Button'
import { Fader } from '../components/Fader'
import { Icon } from '../components/Icon'
import { EmptyState, ErrorState, Loading } from '../components/StateMessage'
import { seatRange, summarize, type ReservationSummary } from '../features/reservations/reservationSummary'
import { reservationWindow } from '../features/reservations/window'
import { useMyReservations } from '../features/reservations/useMyReservations'
import { useDocumentTitle } from '../hooks/useDocumentTitle'
import { useNow } from '../hooks/useNow'
import { useQuery } from '../hooks/useQuery'
import { countdown } from '../lib/countdown'
import type { Reservation } from '../api/types'

function ReservationCard({ summary, now }: { summary: ReservationSummary; now: number }) {
  const { t, date } = useI18n()
  const titleId = useId()
  const { reservation, event, zone, seats } = summary
  const window = reservationWindow(reservation)
  // While it is being paid its clock is stopped: there is no deadline to show.
  const left = reservation.status === 'PAYING' ? null : countdown(reservation.expiresAt, now, window)
  const { rows, numbers } = seatRange(seats)
  return (
    <article className="card reservation-card" aria-labelledby={titleId}>
      <h2 id={titleId} className="h3">{event.name}</h2>
      <p className="muted">{event.venue.name} · {date(event.startsAt)}</p>
      <p className="reservation-card__what">
        <Icon name="seat" size={18} />
        {seats.length ? t('res.seats', { zone: zone.name, row: rows, seats: numbers }) : t('res.places', { zone: zone.name, count: reservation.quantity })}
      </p>
      {left ? (
        <div className="reservation-card__timer">
          <Fader left={left} windowSeconds={window} />
          <span className="figure">{left.label}</span>
        </div>
      ) : <p className="muted">{t('order.processing')}</p>}
      {left?.warning && <p className="timer__warning"><Icon name="warning" size={16} />{t('myres.soon')}</p>}
      <ButtonLink to={`/reservas/${reservation.id}`} size="sm">{left ? t('myres.continue') : t('myres.see')}</ButtonLink>
    </article>
  )
}

function Cards({ reservations }: { reservations: Reservation[] }) {
  const now = useNow()
  const ids = reservations.map((r) => r.id).join(',')
  const summaries = useQuery((signal) => Promise.all(reservations.map((r) => summarize(r, signal))), [ids])
  if (!summaries.data) return <Loading />
  return (
    <div className="stack">
      {summaries.data.map((summary) => <ReservationCard key={summary.reservation.id} summary={summary} now={now} />)}
    </div>
  )
}

export default function MyReservationsPage() {
  const { t, error } = useI18n()
  useDocumentTitle(t('myres.title'))
  const query = useMyReservations()
  const active = query.data?.filter((r) => r.status === 'PAYING' || r.status === 'HELD') ?? []

  return (
    <section className="page page--narrow">
      <h1 className="page__title">{t('myres.title')}</h1>
      <p className="hint"><Icon name="info" size={16} />{t('myres.max')}</p>
      {query.status === 'error' && <ErrorState message={error(query.error.code)} onRetry={query.reload} />}
      {query.status === 'loading' && !query.data && <Loading />}
      {query.data && active.length === 0 && <EmptyState icon="hourglass" title={t('myres.empty')} />}
      {active.length > 0 && <Cards reservations={active} />}
    </section>
  )
}
