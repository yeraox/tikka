import { useEffect, useRef, useState } from 'react'
import { Navigate, useNavigate, useParams, useSearchParams } from 'react-router'
import { ApiError } from '../api/client'
import { catalog, booking } from '../api/endpoints'
import type { Recommendation, ReservationRequest, Seat, Zone } from '../api/types'
import { useI18n } from '../app/I18nProvider'
import { BackLink } from '../components/BackLink'
import { Button } from '../components/Button'
import { Icon } from '../components/Icon'
import { ErrorState, Loading } from '../components/StateMessage'
import { useNotices } from '../app/NoticesProvider'
import { PurchaseSession } from '../features/checkout/PurchaseSession'
import { SeatLegend, SeatMap } from '../features/seats/SeatMap'
import { VenuePicker } from '../features/seats/VenuePlan'
import { useDocumentTitle } from '../hooks/useDocumentTitle'
import { useEventStream } from '../hooks/useEventStream'
import { useQuery } from '../hooks/useQuery'
import { availabilityLevel } from '../lib/zones'
import { UnavailableNotice } from './ErrorPages'

interface Choice {
  quantity: number
  budget?: number
  accessible: boolean
}

function useChoice(): Choice {
  const [params] = useSearchParams()
  const quantity = Math.max(1, Number(params.get('cantidad')) || 2)
  const budget = Number(params.get('presupuesto')) || undefined
  return { quantity, budget, accessible: params.get('accesible') === '1' }
}

/** Seats in a row, "12–13" when consecutive, "12, 14" otherwise. */
function seatNumbers(numbers: number[]): string {
  const sorted = [...numbers].sort((a, b) => a - b)
  const consecutive = sorted.every((n, i) => i === 0 || n === sorted[i - 1] + 1)
  return consecutive && sorted.length > 1 ? `${sorted[0]}–${sorted.at(-1)}` : sorted.join(', ')
}

function GeneralZone({ eventId, zone }: { eventId: string; zone: Zone }) {
  const { t } = useI18n()
  const availability = useQuery((signal) => catalog.availability(eventId, zone.id, signal), [eventId, zone.id])
  if (!availability.data) return <Loading />
  const { available, capacity } = availability.data
  const level = availabilityLevel(available, capacity)
  return (
    <div className="general-zone">
      <div className="general-zone__plan" aria-hidden="true">
        <span className="general-zone__stage">{t('seats.stage')}</span>
        <span className="general-zone__floor">{zone.name}</span>
      </div>
      <p className="general-zone__left">{t('seats.generalLeft', { available, capacity })}</p>
      <div className={`meter meter--${level}`} role="meter" aria-valuemin={0} aria-valuemax={capacity} aria-valuenow={available}
        aria-label={t('seats.generalLeft', { available, capacity })}>
        <span style={{ width: `${(available / Math.max(1, capacity)) * 100}%` }} />
      </div>
      <p className="hint">{t('seats.generalHint')}</p>
    </div>
  )
}

export default function SeatsPage() {
  const { eventId = '' } = useParams()
  const asked = useChoice()
  const navigate = useNavigate()
  const { notify } = useNotices()
  const { t, price, date, error: errorText } = useI18n()

  const eventQuery = useQuery((signal) => catalog.event(eventId, signal), [eventId])
  const purchase = useQuery((signal) => booking.purchase(eventId, signal), [eventId])
  // Not more than the buyer can still buy, whatever the address says. If it cannot be known, the API decides.
  const known = purchase.data !== undefined || purchase.status === 'error'
  const choice = { ...asked, quantity: purchase.data ? Math.min(asked.quantity, Math.max(1, purchase.data.remaining)) : asked.quantity }
  const recQuery = useQuery(
    // The budget is chosen per ticket; the API takes the total.
    (signal) => (known ? catalog.recommendations(eventId, { quantity: choice.quantity, budget: choice.budget && choice.budget * choice.quantity, accessible: choice.accessible }, signal) : Promise.resolve(undefined)),
    [eventId, known, choice.quantity, choice.budget, choice.accessible],
  )
  const recommendation: Recommendation | undefined = recQuery.data?.[0]
  const plan = useQuery((signal) => catalog.eventAvailability(eventId, signal), [eventId])
  /** The zone whose seats are open; null shows the plan of the venue. */
  const [openZone, setOpenZone] = useState<number | null>(null)
  const event = eventQuery.data
  const zoneId = openZone ?? 0
  const zone = event?.zones.find((z) => z.id === openZone)
  const seated = zone?.type === 'SEATED'

  const seatsQuery = useQuery(
    (signal) => (seated ? catalog.seats(eventId, zoneId, signal) : Promise.resolve([] as Seat[])),
    [eventId, zoneId, seated],
  )
  const [selected, setSelected] = useState<number[]>([])
  const [declared, setDeclared] = useState(false)
  const [notice, setNotice] = useState<string | null>(null)
  const [pending, setPending] = useState(false)
  const [unavailable, setUnavailable] = useState(false)
  useDocumentTitle(event?.name)

  // Many changes arrive together in a busy sale: the counts are asked for at most once every half second.
  const refresh = useRef<ReturnType<typeof setTimeout>>(undefined)
  useEffect(() => () => clearTimeout(refresh.current), [])
  const refreshPlan = () => {
    clearTimeout(refresh.current)
    refresh.current = setTimeout(plan.reload, 500)
  }

  const online = useEventStream(eventId, {
    // Changes made while the connection was down were missed: ask for everything again.
    reconnected: () => {
      seatsQuery.reload()
      plan.reload()
      recQuery.reload()
    },
    places: refreshPlan,
    seats: (change) => {
      refreshPlan()
      if (change.status !== 'FREE' && recommendation?.seats.some((s) => change.seatIds.includes(s.id))) recQuery.reload()
      if (change.zoneId !== zoneId || !seatsQuery.data) return
      const ids = new Set(change.seatIds)
      seatsQuery.setData(seatsQuery.data.map((s) => (ids.has(s.id) ? { ...s, status: change.status } : s)))
      if (change.status !== 'FREE') setSelected((list) => list.filter((id) => !ids.has(id)))
    },
  })

  if (unavailable) return <UnavailableNotice onRetry={() => setUnavailable(false)} />
  if (eventQuery.status === 'error') return <ErrorState message={errorText(eventQuery.error.code)} onRetry={eventQuery.reload} />
  if (!event || !known) return <Loading />

  if (purchase.data && !pending && (purchase.data.held > 0 || purchase.data.remaining === 0)) return <Navigate to={`/eventos/${eventId}`} replace />

  const seats = seatsQuery.data ?? []
  const chosenSeats = seats.filter((s) => selected.includes(s.id))
  const needsDeclaration = chosenSeats.some((s) => s.accessible)
  const usingMap = selected.length > 0
  const useRecommendation = !usingMap && recommendation !== undefined && (zone === undefined || recommendation.zoneId === zoneId)

  const toggle = (seat: Seat) => {
    setNotice(null)
    setSelected((list) => {
      if (list.includes(seat.id)) return list.filter((id) => id !== seat.id)
      return list.length >= choice.quantity ? [...list.slice(1), seat.id] : [...list, seat.id]
    })
  }

  const pickZone = (next: Zone | null) => {
    setOpenZone(next?.id ?? null)
    setSelected([])
    setNotice(null)
  }

  const reserve = async (request: ReservationRequest) => {
    setPending(true)
    setNotice(null)
    try {
      const reservation = await booking.reserve(eventId, request)
      navigate(`/reservas/${reservation.id}`)
    } catch (e) {
      const code = e instanceof ApiError ? e.code : undefined
      if (code === 'SEATS_UNAVAILABLE') {
        setNotice(t('seats.gone'))
        setSelected([])
        seatsQuery.reload()
        recQuery.reload()
        plan.reload()
      } else if (code === 'CHECKOUT_EXPIRED') {
        notify({ tone: 'warning', title: t('session.over'), text: t('session.overText') })
        navigate(`/eventos/${eventId}`, { replace: true })
      } else if (code === 'RESERVATIONS_UNAVAILABLE') {
        setUnavailable(true)
      } else {
        setNotice(errorText(code))
      }
    } finally {
      setPending(false)
    }
  }

  const reserveLabel = (numbered: boolean, count: number) => (numbered
    ? t(count === 1 ? 'seats.reserveOne' : 'seats.reserve', { count })
    : t(count === 1 ? 'seats.reservePlacesOne' : 'seats.reservePlaces', { count }))
  const each = Number(zone?.price ?? 0)
  let action: { label: string; request: ReservationRequest; ready: boolean; total: number; summary: string } | null
  if (useRecommendation) {
    const rows = [...new Set(recommendation.seats.map((s) => s.row))].join(', ')
    const places = recommendation.seats.length === 0
    action = {
      label: reserveLabel(!places, recommendation.quantity),
      request: places
        ? { zoneId: recommendation.zoneId, quantity: recommendation.quantity }
        : { zoneId: recommendation.zoneId, seatIds: recommendation.seats.map((s) => s.id), accessibilityDeclared: choice.accessible },
      ready: places || !choice.accessible || declared,
      total: Number(recommendation.total),
      summary: places
        ? t('seats.recommendedPlaces', { zone: recommendation.zoneName, count: recommendation.quantity })
        : t('seats.recommendedSeats', { zone: recommendation.zoneName, row: rows, seats: seatNumbers(recommendation.seats.map((s) => s.number)) }),
    }
  } else if (!zone) {
    action = null
  } else if (!seated) {
    action = {
      label: reserveLabel(false, choice.quantity),
      request: { zoneId, quantity: choice.quantity },
      ready: true,
      total: each * choice.quantity,
      summary: t('seats.recommendedPlaces', { zone: zone.name, count: choice.quantity }),
    }
  } else {
    const rows = [...new Set(chosenSeats.map((s) => s.row))].join(', ')
    action = {
      label: reserveLabel(true, choice.quantity),
      request: { zoneId, seatIds: chosenSeats.map((s) => s.id), accessibilityDeclared: needsDeclaration },
      ready: chosenSeats.length === choice.quantity && (!needsDeclaration || declared),
      total: each * chosenSeats.length,
      summary: chosenSeats.length
        ? t('seats.recommendedSeats', { zone: zone.name, row: rows, seats: seatNumbers(chosenSeats.map((s) => s.number)) })
        : t('seats.choose', { count: choice.quantity }),
    }
  }
  const declarationNeeded = (useRecommendation && choice.accessible && recommendation.seats.length > 0) || (usingMap && needsDeclaration)

  const recommendedSeats = useRecommendation && recommendation.zoneId === zoneId ? recommendation.seats.map((x) => x.id) : []
  const recommendedZone = recommendation ? event.zones.find((z) => z.id === recommendation.zoneId) : undefined
  const prefs = `/eventos/${eventId}/preferencias`

  return (
    <section className="seats-page">
      <BackLink to={prefs} />
      <PurchaseSession eventId={eventId} />
      <header className="seats-page__header">
        <h1 className="h2">{event.name}</h1>
        <p className="muted">{event.venue.name} · {date(event.startsAt)}</p>
        <ul className="chips" aria-label={t('prefs.title')}>
          <li className="chip chip--static"><Icon name="seat" size={16} />{t(choice.quantity === 1 ? 'seats.ticketsOne' : 'seats.tickets', { count: choice.quantity })}</li>
          {choice.budget && <li className="chip chip--static"><Icon name="sliders" size={16} />{t('seats.upTo', { price: price(choice.budget) })}</li>}
          {choice.accessible && <li className="chip chip--static"><Icon name="wheelchair" size={16} />{t('seats.accessible')}</li>}
        </ul>
      </header>

      {!online && (
        <p className="banner banner--offline" role="status"><Icon name="offline" size={18} />{t('seats.offline')}</p>
      )}
      {notice && <p className="notice" role="alert"><Icon name="info" size={18} />{notice}</p>}

      <div className="seats-page__layout">
        <div className="seats-page__map">
          {!zone ? (
            plan.data ? (
              <VenuePicker event={event} availability={plan.data} recommendedZone={recommendation?.zoneId} onPick={pickZone} />
            ) : plan.status === 'error' ? <ErrorState message={errorText(plan.error.code)} onRetry={plan.reload} /> : <Loading />
          ) : (
            <>
              <div className="zone-head">
                <Button variant="quiet" onClick={() => pickZone(null)}><Icon name="back" size={18} />{t('plan.back')}</Button>
                <p className="zone-head__name">{zone.name} <span className="muted">{price(zone.price)}</span></p>
              </div>
              {seated ? (
                seatsQuery.data ? (
                  <>
                    <SeatMap zoneName={zone.name} facing={event.venue.type === 'STADIUM' ? t('seats.pitch') : event.venue.type === 'ROUND_ARENA' ? t('plan.floor') : undefined} seats={seats} selected={selected} recommended={recommendedSeats} onToggle={toggle} />
                    <SeatLegend />
                  </>
                ) : <Loading />
              ) : <GeneralZone eventId={eventId} zone={zone} />}
            </>
          )}
        </div>

        <aside className={`sheet ${zone ? '' : 'sheet--below'}`} aria-label={t('seats.yourSelection')}>
          {useRecommendation ? (
            <p className="sheet__eyebrow"><Icon name="star" size={16} />{t('seats.recommended', { count: choice.quantity })}</p>
          ) : (
            <p className="sheet__eyebrow">{usingMap ? t('seats.chosen', { chosen: selected.length, count: choice.quantity }) : t('seats.yourSelection')}</p>
          )}
          <p className="sheet__summary">{action ? action.summary : t('plan.pickFirst')}</p>
          {action && action.total > 0 && (
            <p className="sheet__total">
              {t('seats.total', { total: price(action.total), each: price(useRecommendation ? recommendation.pricePerPlace : each) })}
            </p>
          )}
          {!recQuery.data?.length && recQuery.status === 'success' && !usingMap && (
            <p className="hint">{t('seats.noRecommendation')}</p>
          )}
          {declarationNeeded && (
            <label className="checkbox">
              <input type="checkbox" checked={declared} onChange={(e) => setDeclared(e.target.checked)} />
              <span>{t('seats.declare')}</span>
            </label>
          )}
          {action && (
            <Button block disabled={!action.ready || pending || !online} onClick={() => reserve(action.request)}>
              {online ? action.label : t('seats.reconnect')}
            </Button>
          )}
          {useRecommendation && recommendedZone && zone?.id !== recommendedZone.id && recommendation.seats.length > 0 && (
            <Button variant="quiet" block onClick={() => pickZone(recommendedZone)}>
              <Icon name="pin" size={18} />{t('seats.showRecommended')}
            </Button>
          )}
        </aside>
      </div>
    </section>
  )
}
