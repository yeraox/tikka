import { useState } from 'react'
import { useNavigate, useParams } from 'react-router'
import { ApiError } from '../api/client'
import { catalog, orders } from '../api/endpoints'
import type { Seat } from '../api/types'
import { useI18n } from '../app/I18nProvider'
import { useNotices } from '../app/NoticesProvider'
import { BackLink } from '../components/BackLink'
import { Button } from '../components/Button'
import { Icon } from '../components/Icon'
import { ErrorState, Loading } from '../components/StateMessage'
import { ZoneSeats } from '../features/seats/ZoneSeats'
import { purchaseSummary } from '../features/tickets/ticketText'
import { useDocumentTitle } from '../hooks/useDocumentTitle'
import { useNow } from '../hooks/useNow'
import { useQuery } from '../hooks/useQuery'
import { canChangeDate } from '../lib/countdown'

/** The same purchase for another date of the event: as many places, in the same zone and at the same price. */
export default function ChangeDatePage() {
  const { orderId = '' } = useParams()
  const { t, date, error: errorText } = useI18n()
  const { notify } = useNotices()
  const navigate = useNavigate()
  const now = useNow(30_000)
  const query = useQuery(async (signal) => {
    const tickets = (await orders.tickets(signal)).filter((ticket) => ticket.orderId === orderId)
    return tickets.length ? { tickets, event: await catalog.event(tickets[0].eventId, signal) } : null
  }, [orderId])
  const [to, setTo] = useState<number | null>(null)
  const [selected, setSelected] = useState<number[]>([])
  const [declared, setDeclared] = useState(false)
  const [failure, setFailure] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)
  const first = query.data?.tickets[0]
  const seated = first?.seatId != null
  const seats = useQuery(async (signal) => (to && seated ? { to, seats: await catalog.seats(to, first.zoneId!, signal) } : null), [to, seated, first?.zoneId])
  useDocumentTitle(t('tickets.changeDate'))

  if (query.status === 'error') return <ErrorState message={errorText(query.error.code)} onRetry={query.reload} />
  if (query.data === undefined) return <Loading />
  if (!query.data || !first) return <ErrorState message={t('tickets.notFound')} />
  const { tickets, event } = query.data
  const others = (event.functions ?? []).filter((f) => f.id !== first.eventId && canChangeDate(f.startsAt, now))
  const map = seats.data && seats.data.to === to ? seats.data.seats : undefined
  const accessible = map?.some((s) => s.accessible && selected.includes(s.id)) ?? false
  const ready = to !== null && (!seated || selected.length === tickets.length) && (!accessible || declared)

  const pick = (id: number) => {
    setTo(id)
    setSelected([])
    setFailure(null)
  }
  const toggle = (seat: Seat) => {
    setFailure(null)
    setDeclared(false)
    if (selected.includes(seat.id)) setSelected(selected.filter((id) => id !== seat.id))
    else if (selected.length >= tickets.length) setFailure(t('tickets.changeSeats', { count: tickets.length }))
    else setSelected([...selected, seat.id])
  }
  const confirm = async () => {
    if (to === null) return
    setBusy(true)
    setFailure(null)
    try {
      await orders.changeFunction(orderId, seated ? { eventId: to, seatIds: selected, accessibilityDeclared: accessible && declared } : { eventId: to })
      notify({ tone: 'success', title: t('tickets.changed') })
      navigate(`/entradas/compra/${orderId}`, { replace: true })
    } catch (e) {
      setFailure(errorText(e instanceof ApiError ? e.code : undefined))
      setSelected([])
      seats.reload()
      setBusy(false)
    }
  }

  return (
    <section className="page page--wide">
      <BackLink to={`/entradas/compra/${orderId}`} />
      <header>
        <h1 className="page__title">{t('tickets.changeDate')}</h1>
        <p className="muted">{first.eventName} · {date(first.startsAt)}</p>
        <p>{purchaseSummary(tickets, t)}</p>
      </header>
      {others.length === 0 && <p className="callout callout--info"><Icon name="info" size={18} />{t('tickets.noOtherDates')}</p>}
      {others.length > 0 && (
        <fieldset className="segmented segmented--wrap">
          <legend>{t('tickets.newDate')}</legend>
          {others.map((f) => (
            <label key={f.id}><input type="radio" name="date" checked={to === f.id} onChange={() => pick(f.id)} /><span>{date(f.startsAt)}</span></label>
          ))}
        </fieldset>
      )}
      {to !== null && seated && (map ? (
        <>
          <p className="hint">{t('tickets.changeSeats', { count: tickets.length })}</p>
          <ZoneSeats venueType={event.venue.type} category={event.category} zoneNames={event.zones.map((z) => z.name)} zoneName={first.zoneName} seats={map}
            selected={selected} onToggle={toggle} />
        </>
      ) : seats.status === 'error' ? <ErrorState message={errorText(seats.error.code)} onRetry={seats.reload} /> : <Loading />)}
      {accessible && (
        <label className="checkbox">
          <input type="checkbox" checked={declared} onChange={(e) => setDeclared(e.target.checked)} />
          <span>{t('seats.declare')}</span>
        </label>
      )}
      {failure && <p className="form-error" role="alert"><Icon name="alert" size={18} />{failure}</p>}
      {to !== null && <Button disabled={!ready || busy} onClick={confirm}>{t('tickets.changeConfirm')}</Button>}
    </section>
  )
}
