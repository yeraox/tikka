import { useEffect, useState } from 'react'
import { useLocation, useNavigate, useParams } from 'react-router'
import { ApiError } from '../api/client'
import { booking, orders } from '../api/endpoints'
import { useI18n } from '../app/I18nProvider'
import { BackLink } from '../components/BackLink'
import { Button, ButtonLink } from '../components/Button'
import { Dialog } from '../components/Dialog'
import { Fader } from '../components/Fader'
import { Icon } from '../components/Icon'
import { ErrorState, Loading } from '../components/StateMessage'
import { loadReservationSummary, seatRange, summarize } from '../features/reservations/reservationSummary'
import { reservationWindow } from '../features/reservations/window'
import { useDocumentTitle } from '../hooks/useDocumentTitle'
import { useNow } from '../hooks/useNow'
import { useQuery } from '../hooks/useQuery'
import { countdown } from '../lib/countdown'

export default function ReservationPage() {
  const { reservationId = '' } = useParams()
  const location = useLocation()
  const navigate = useNavigate()
  const { t, price, error: errorText } = useI18n()
  const now = useNow()
  const query = useQuery((signal) => loadReservationSummary(reservationId, signal), [reservationId])
  const [card, setCard] = useState('')
  const [message, setMessage] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)
  const [confirming, setConfirming] = useState(false)
  const declined = (location.state as { declined?: boolean } | null)?.declined === true
  useDocumentTitle(t('res.title'))
  // While the bank answers the reservation has no deadline: ask again until it can be paid, or is gone.
  const paying = query.data?.reservation.status === 'PAYING'
  useEffect(() => {
    if (!paying || query.status === 'loading') return
    const id = setTimeout(query.reload, 1000)
    return () => clearTimeout(id)
  }, [paying, query.status, query.reload])

  if (query.status === 'error') {
    return query.error.status === 404
      ? (
        <>
          <ErrorState message={t('res.gone')} />
          <div className="stack stack--narrow">
            <ButtonLink to="/entradas" block>{t('order.seeTickets')}</ButtonLink>
            <ButtonLink to="/eventos" variant="quiet" block>{t('order.toCatalog')}</ButtonLink>
          </div>
        </>
      )
      : <ErrorState message={errorText(query.error.code)} onRetry={query.reload} />
  }
  if (!query.data) return <Loading />

  const { reservation, event, zone, seats, total } = query.data
  if (paying) {
    return (
      <section className="page page--center" aria-busy="true">
        <span className="ring" aria-hidden="true" />
        <h1 className="h2" role="status">{t('order.processing')}</h1>
        <p className="muted">{t('order.safe')}</p>
      </section>
    )
  }
  const window = reservationWindow(reservation)
  const left = countdown(reservation.expiresAt, now, window)
  const { rows, numbers } = seatRange(seats)
  const what = seats.length
    ? t('res.seats', { zone: zone.name, row: rows, seats: numbers })
    : t('res.places', { zone: zone.name, count: reservation.quantity })
  const validCard = /^\d{13,19}$/.test(card)

  const run = async (action: () => Promise<void>) => {
    setBusy(true)
    setMessage(null)
    try {
      await action()
    } catch (e) {
      setMessage(errorText(e instanceof ApiError ? e.code : undefined))
    } finally {
      setBusy(false)
    }
  }

  const extend = () => run(async () => query.setData(await summarize(await booking.extend(reservation.id))))
  const release = () => run(async () => {
    await booking.release(reservation.id)
    navigate(`/eventos/${event.id}/plazas`, { replace: true })
  })
  const pay = () => run(async () => {
    if (busy) return
    try {
      const order = await orders.pay(reservation.id, card)
      navigate(`/pedidos/${order.id}`)
    } catch (e) {
      // The payment may have gone through even if its answer never came: the reservation knows how it is.
      if (!(e instanceof ApiError) || e.status === 0 || e.status >= 500 || e.code === 'PAYMENT_IN_PROGRESS' || e.status === 404) query.reload()
      throw e
    }
  })

  if (left.done) {
    return (
      <section className="page page--center">
        <Icon name="clock" size={40} className="state__icon" />
        <h1 className="h2">{t('res.expired')}</h1>
        <p className="muted">{t('order.releasedText')}</p>
        <ButtonLink to={`/eventos/${event.id}/plazas`}>{t('order.chooseOther')}</ButtonLink>
      </section>
    )
  }

  return (
    <section className="page page--narrow reservation">
      <BackLink to={`/eventos/${event.id}`} />
      <h1 className="page__title">{t('res.title')}</h1>

      {declined && (
        <div className="callout callout--error" role="alert">
          <Icon name="alert" />
          <div>
            <p className="callout__title">{t('res.declined')}</p>
            <p>{t('res.declinedText')}</p>
          </div>
        </div>
      )}

      <div className={`card timer ${left.warning ? 'timer--warning' : ''}`}>
        <div className="timer__main">
          <p className="timer__figure" role="timer" aria-live="off">
            {left.warning && <Icon name="warning" size={22} />}
            {t('res.left', { time: left.label })}
          </p>
          <Fader left={left} windowSeconds={window} />
          {left.warning && <p className="timer__warning" role="status"><Icon name="alert" size={16} />{t('res.leftShort')}</p>}
        </div>
        {reservation.extended
          ? <span className="tag tag--muted"><Icon name="check" size={14} />{t('res.extended')}</span>
          : (
            <Button variant="secondary" size="sm" onClick={extend} disabled={busy}>
              {t('res.extend')} <span className="muted">{t('res.extendOnce')}</span>
            </Button>
          )}
      </div>

      <dl className="card summary">
        <div className="summary__row"><Icon name="seat" /><dt className="visually-hidden">{t('nav.events')}</dt><dd className="b">{event.name} · {event.venue.name}</dd></div>
        <div className="summary__row"><dt className="visually-hidden">{t('seats.zone')}</dt><dd>{what}</dd></div>
        <div className="summary__row"><dt className="visually-hidden">Total</dt><dd className="b">{t('res.total', { total: price(total) })}</dd></div>
      </dl>

      <form className="card form" onSubmit={(e) => { e.preventDefault(); if (validCard) pay() }}>
        <div className="field">
          <label htmlFor="card">{t('res.card')}</label>
          <div className="input-with-icon">
            <input id="card" inputMode="numeric" autoComplete="cc-number" value={card} maxLength={19}
              onChange={(e) => setCard(e.target.value.replace(/\D/g, ''))} aria-describedby="card-hint" />
            <Icon name="card" />
          </div>
          <p id="card-hint" className="hint">{t('res.cardHint')}</p>
        </div>
        {message && <p className="form-error" role="alert"><Icon name="alert" size={18} />{message}</p>}
        <Button type="submit" block disabled={!validCard || busy}>{t('res.pay', { total: price(total) })}</Button>
        <p className="hint hint--center">{t('res.frozen')}</p>
      </form>

      <Button variant="quiet" onClick={() => setConfirming(true)}>{t('res.release')}</Button>

      <Dialog
        open={confirming}
        title={t('res.releaseTitle')}
        onClose={() => setConfirming(false)}
        actions={
          <>
            <Button autoFocus onClick={() => setConfirming(false)}>{t('res.keep')}</Button>
            <Button variant="danger" onClick={() => { setConfirming(false); release() }}>{t('res.releaseYes')}</Button>
          </>
        }
      >
        <p className="muted">{what}. {t('res.releaseText')}</p>
      </Dialog>
    </section>
  )
}
