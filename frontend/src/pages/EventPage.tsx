import { useParams } from 'react-router'
import { booking, catalog } from '../api/endpoints'
import type { Availability, EventDetail } from '../api/types'
import { useAuth } from '../app/AuthProvider'
import { useI18n } from '../app/I18nProvider'
import { BackLink } from '../components/BackLink'
import { Button, ButtonLink } from '../components/Button'
import { Icon } from '../components/Icon'
import { Plate } from '../components/Plate'
import { ErrorState, Loading } from '../components/StateMessage'
import { useDocumentTitle } from '../hooks/useDocumentTitle'
import { useNow } from '../hooks/useNow'
import { useQuery } from '../hooks/useQuery'
import { opensIn } from '../lib/countdown'
import { coverFor } from '../lib/covers'
import { availabilityLevel, priceBands, toneOf, zoneGroups } from '../lib/zones'
import { NotFoundPage } from './ErrorPages'

async function loadEvent(id: string, buyer: boolean, signal: AbortSignal) {
  const [event, zones, purchase, reservations] = await Promise.all([
    catalog.event(id, signal),
    catalog.eventAvailability(id, signal),
    buyer ? booking.purchase(id, signal) : Promise.resolve(null),
    buyer ? booking.mine(signal) : Promise.resolve([]),
  ])
  const byZone = new Map(zones.map((z) => [z.zoneId, z]))
  const availability: Availability[] = event.zones.map((z) => byZone.get(z.id) ?? { capacity: 0, available: 0 })
  return { event, availability, purchase, unfinished: reservations.find((r) => r.eventId === event.id) }
}

type Sale = 'notYet' | 'open' | 'closed'

function ZoneRows({ event, availability, sale }: { event: EventDetail; availability: Availability[]; sale: Sale }) {
  const { t, price } = useI18n()
  const bands = priceBands(event.zones)
  return (
    <ul className="zone-list" aria-label={t('event.zones')}>
      {zoneGroups(event.zones, availability).map((group) => {
        const level = availabilityLevel(group.available, group.capacity)
        const state = sale === 'notYet'
          ? <span className="zone-row__state zone-row__state--muted"><Icon name="clock" size={16} />{t('event.notYet')}</span>
          : sale === 'closed'
            ? <span className="zone-row__state zone-row__state--muted"><Icon name="ban" size={16} />{t('event.closed')}</span>
            : level === 'soldOut'
              ? <span className="zone-row__state zone-row__state--muted"><Icon name="ban" size={16} />{t('event.soldOutZone')}</span>
              : level === 'few'
                ? <span className="zone-row__state zone-row__state--few"><Icon name="warning" size={16} />{t('event.fewLeft')}</span>
                : <span className="zone-row__state zone-row__state--ok"><Icon name="ok" size={16} />{t('event.available')}</span>
        return (
          <li key={group.name} className="zone-row">
            <span className={`zone-chip zone-chip--${toneOf(bands, group.max)}`} aria-hidden="true" />
            <span className="zone-row__name">
              <span className="zone-row__title">{group.name}</span>
              <span className="zone-row__note">
                {group.type === 'SEATED' ? t('event.seated') : t('event.general')}
                {group.count > 1 && ` · ${t('event.sections', { count: group.count })}`}
              </span>
            </span>
            <span className="zone-row__price">
              <span className="figure">{group.min === group.max ? price(group.max) : `${price(group.min)} – ${price(group.max)}`}</span>
              {state}
            </span>
          </li>
        )
      })}
    </ul>
  )
}

function OpeningCountdown({ saleOpensAt, now }: { saleOpensAt: string; now: number }) {
  const { t } = useI18n()
  const left = opensIn(saleOpensAt, now)
  return (
    <div className="opening">
      <h2 className="opening__title">{t('event.opensTitle')}</h2>
      <div className="opening__plates" role="timer" aria-live="off">
        {([...(left.days ? [['days', 'event.days'] as const] : []), ['hours', 'event.hours'], ['minutes', 'event.minutes'],
          ...(left.days ? [] : [['seconds', 'event.seconds'] as const])] as const).map(([part, label]) => (
          <span key={part} className="opening__part">
            <Plate size="lg">{left[part]}</Plate>
            <span className="opening__label">{t(label)}</span>
          </span>
        ))}
      </div>
      <p className="muted">{t('event.opensHint')}</p>
    </div>
  )
}

export default function EventPage() {
  const { eventId = '' } = useParams()
  const { t, price, date, error: errorText } = useI18n()
  const { account } = useAuth()
  const now = useNow()
  const buyer = account?.role === 'BUYER'
  const query = useQuery((signal) => loadEvent(eventId, buyer, signal), [eventId, buyer])
  useDocumentTitle(query.data?.event.name)

  if (query.status === 'error' && [400, 404].includes(query.error.status)) return <NotFoundPage />
  if (query.status === 'error') return <ErrorState message={errorText(query.error.code)} onRetry={query.reload} />
  if (!query.data) return <Loading />

  const { event, availability, purchase, unfinished } = query.data
  // One purchase per account and event, whatever the number of tickets.
  const bought = !unfinished && purchase !== null && purchase.bought > 0
  const sale: Sale = Date.parse(event.saleClosesAt) <= now ? 'closed' : opensIn(event.saleOpensAt, now).open ? 'open' : 'notYet'
  const open = sale === 'open'
  const soldOut = availability.every((a) => a.available === 0)
  const minPrice = Math.min(...event.zones.map((z) => Number(z.price)))
  const next = `/eventos/${event.id}/preferencias`
  const buyTo = account ? next : `/acceso?volver=${encodeURIComponent(next)}`

  return (
    <article className="event">
      <BackLink to="/" />
      <img className="event__cover" src={coverFor(event.category)} alt="" width={1600} height={900} />
      <div className="event__body">
        <header className="event__header">
          <p className="event__date">{date(event.startsAt)}</p>
          <h1 className="event__title">{event.name}</h1>
          <p className="muted">{event.venue.name}</p>
        </header>
        <section className="event__zones card">
          <h2 className="h3">{t('event.zones')}</h2>
          <ZoneRows event={event} availability={availability} sale={sale} />
        </section>
        {sale === 'notYet' && <OpeningCountdown saleOpensAt={event.saleOpensAt} now={now} />}
        <div className="event__buy">
            <p className="muted">{t('event.fromFinal', { price: price(minPrice) })}</p>
            {bought && (
              <>
                <p className="callout callout--ok"><Icon name="check" size={18} />{t('event.bought')}</p>
                <ButtonLink to="/entradas" block variant="secondary">{t('order.seeTickets')}</ButtonLink>
              </>
            )}
            {unfinished && (
              <ButtonLink to={`/reservas/${unfinished.id}`} block>{t(unfinished.status === 'PAYING' ? 'unfinished.see' : 'unfinished.finish')}</ButtonLink>
            )}
            {open && !soldOut && !bought && !unfinished && <ButtonLink to={buyTo} state={{ entering: true }} block>{t('event.buy')}</ButtonLink>}
            {open && soldOut && !bought && !unfinished && <Button block disabled>{t('catalog.soldOut')}</Button>}
            {open && !soldOut && <p className="muted">{t('event.openUntil', { date: date(event.saleClosesAt) })}</p>}
            {sale === 'closed' && !unfinished && <Button variant="secondary" block disabled>{t('event.closed')}</Button>}
            {sale === 'notYet' && <Button variant="secondary" block disabled>{t('event.availableAt', { date: date(event.saleOpensAt) })}</Button>}
        </div>
      </div>
    </article>
  )
}
