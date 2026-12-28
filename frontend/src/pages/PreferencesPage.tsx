import { useState } from 'react'
import { Navigate, useNavigate, useParams } from 'react-router'
import { booking, catalog } from '../api/endpoints'
import { DEFAULT_PURCHASE_LIMIT } from '../api/types'
import { useI18n } from '../app/I18nProvider'
import { BackLink } from '../components/BackLink'
import { Button } from '../components/Button'
import { PurchaseSession } from '../features/checkout/PurchaseSession'
import { Icon } from '../components/Icon'
import { ErrorState, Loading } from '../components/StateMessage'
import { Stepper } from '../components/Stepper'
import { useDocumentTitle } from '../hooks/useDocumentTitle'
import { useQuery } from '../hooks/useQuery'
import { priceBands, toneOf, zoneGroups } from '../lib/zones'

export default function PreferencesPage() {
  const { eventId = '' } = useParams()
  const { t, price, date, error: errorText } = useI18n()
  const navigate = useNavigate()
  const query = useQuery(
    (signal) => Promise.all([catalog.event(eventId, signal), booking.purchase(eventId, signal)]),
    [eventId],
  )
  const [quantity, setQuantity] = useState(2)
  const [budget, setBudget] = useState<number | null>(null)
  const [accessible, setAccessible] = useState(false)
  useDocumentTitle(t('prefs.title'))

  if (query.status === 'error') return <ErrorState message={errorText(query.error.code)} onRetry={query.reload} />
  if (!query.data) return <Loading />

  const [event, purchase] = query.data
  // Nothing left to buy (all bought, or a reservation to finish): the event page says why and what to do.
  if (purchase.remaining === 0 || purchase.held > 0) return <Navigate to={`/eventos/${event.id}`} replace />
  const perPerson = event.purchaseLimit ?? DEFAULT_PURCHASE_LIMIT
  const limit = Math.max(1, Math.min(perPerson, purchase.remaining))
  const bands = priceBands(event.zones)
  const prices = event.zones.map((z) => Number(z.price))
  const top = Math.ceil(Math.max(...prices) / 10) * 10 + 20
  const perTicket = budget ?? Math.ceil(Math.max(...prices))
  const fitting = event.zones.filter((z) => Number(z.price) <= perTicket)
  const count = Math.min(quantity, limit)

  const next = () => {
    const params = new URLSearchParams({ cantidad: String(count), presupuesto: String(perTicket), accesible: accessible ? '1' : '0' })
    navigate(`/eventos/${event.id}/plazas?${params}`)
  }

  return (
    <section className="page page--narrow">
      <BackLink to={`/eventos/${event.id}`} />
      <PurchaseSession eventId={eventId} />
      <header>
        <h1 className="page__title">{t('prefs.title')}</h1>
        <p className="muted">{event.name} · {date(event.startsAt)}</p>
      </header>
      <div className="card form">
        <Stepper label={t('prefs.quantity')} value={count} min={1} max={limit} onChange={setQuantity}
          lessLabel={t('prefs.less')} moreLabel={t('prefs.more')} hint={purchase.bought > 0 ? undefined : t('prefs.max', { limit })} />
        {purchase.bought > 0 && (
          <p className="hint hint--info">
            <Icon name="ticket" size={16} />
            {purchase.remaining === 1
              ? t('prefs.remainingOne', { limit: perPerson })
              : t('prefs.remaining', { count: purchase.remaining, limit: perPerson })}
          </p>
        )}
        {count >= limit && purchase.bought === 0 && <p className="hint hint--info" role="status"><Icon name="info" size={16} />{t('prefs.limitReached', { limit })}</p>}
        <div className="field">
          <div className="field__row">
            <label htmlFor="budget" id="budget-label">{t('prefs.budget')}</label>
            <output htmlFor="budget" className="figure figure--small">{price(perTicket)}</output>
          </div>
          <input id="budget" aria-labelledby="budget-label" aria-valuetext={price(perTicket)} type="range" min={1} max={top} step={1} value={perTicket} onChange={(e) => setBudget(Number(e.target.value))} />
        </div>
        <label className="switch">
          <input type="checkbox" role="checkbox" checked={accessible} onChange={(e) => setAccessible(e.target.checked)} aria-describedby="accessible-hint" />
          <span className="switch__track" aria-hidden="true" />
          <span>{t('prefs.accessible')}</span>
        </label>
        <p id="accessible-hint" className="hint">{t('prefs.accessibleHint')}</p>
      </div>
      <ul className="fit-list" aria-label={t('event.zones')}>
        {zoneGroups(event.zones).map((zone) => {
          const fits = zone.min <= perTicket
          return (
            <li key={zone.name} className={`fit ${fits ? '' : 'fit--out'}`}>
              <span className={`zone-chip zone-chip--${toneOf(bands, zone.max)}`} aria-hidden="true" />
              <span className="grow">{zone.name} {zone.min === zone.max ? price(zone.max) : `${price(zone.min)} – ${price(zone.max)}`}</span>
              <Icon name={fits ? 'check' : 'close'} size={18} />
              <span>{fits ? t('prefs.fits') : t('prefs.overBudget')}</span>
            </li>
          )
        })}
      </ul>
      {fitting.length === 0 && <p className="form-error" role="alert"><Icon name="alert" size={18} />{t('prefs.noneFits')}</p>}
      <Button block disabled={fitting.length === 0} onClick={next}>{t('prefs.next')}</Button>
    </section>
  )
}
