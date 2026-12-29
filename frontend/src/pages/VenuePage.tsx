import { useState } from 'react'
import { useParams } from 'react-router'
import { catalog } from '../api/endpoints'
import type { Zone } from '../api/types'
import { useI18n } from '../app/I18nProvider'
import { BackLink } from '../components/BackLink'
import { Button } from '../components/Button'
import { Icon } from '../components/Icon'
import { ErrorState, Loading } from '../components/StateMessage'
import { VenuePicker } from '../features/seats/VenuePlan'
import { ZoneSeats } from '../features/seats/ZoneSeats'
import { useDocumentTitle } from '../hooks/useDocumentTitle'
import { useQuery } from '../hooks/useQuery'

/** The plan of the venue, to have a look before the sale opens. Nothing can be chosen yet. */
export default function VenuePage() {
  const { eventId = '' } = useParams()
  const { t, date, price, error } = useI18n()
  const query = useQuery((signal) => Promise.all([catalog.event(eventId, signal), catalog.eventAvailability(eventId, signal)]), [eventId])
  const [zone, setZone] = useState<Zone | null>(null)
  const seats = useQuery(async (signal) => (zone?.type === 'SEATED' ? { zone: zone.id, seats: await catalog.seats(eventId, zone.id, signal) } : null), [eventId, zone?.id])
  useDocumentTitle(query.data?.[0].name)

  if (query.status === 'error') return <ErrorState message={error(query.error.code)} onRetry={query.reload} />
  if (!query.data) return <Loading />
  const [event, availability] = query.data
  return (
    <section className="seats-page">
      <BackLink to={`/eventos/${eventId}`} />
      <header className="seats-page__header">
        <h1 className="h2">{event.name}</h1>
        <p className="muted">{event.venue.name} · {date(event.startsAt)}</p>
      </header>
      <p className="callout callout--info"><Icon name="info" size={18} />{t('event.planOnly', { date: date(event.saleOpensAt) })}</p>
      {!zone ? <VenuePicker event={event} availability={availability} onPick={setZone} /> : (
        <>
          <div className="zone-head">
            <Button variant="quiet" onClick={() => setZone(null)}><Icon name="back" size={18} />{t('plan.back')}</Button>
            <p className="zone-head__name">{zone.name} <span className="muted">{price(zone.price)}</span></p>
          </div>
          {zone.type === 'GENERAL' && <p>{t('seats.generalHint')}</p>}
          {zone.type === 'SEATED' && (seats.data?.zone === zone.id
            ? <ZoneSeats venueType={event.venue.type} category={event.category} zoneNames={event.zones.map((z) => z.name)} zoneName={zone.name} seats={seats.data.seats} selected={[]} />
            : seats.status === 'error' ? <ErrorState message={error(seats.error.code)} onRetry={seats.reload} /> : <Loading />)}
        </>
      )}
    </section>
  )
}
