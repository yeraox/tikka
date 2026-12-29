import { useState } from 'react'
import type { EventDetail, Zone, ZoneAvailability } from '../../api/types'
import { useI18n } from '../../app/I18nProvider'
import { Icon } from '../../components/Icon'
import { availabilityLevel, priceBands, toneOf, type PriceBand } from '../../lib/zones'
import { PlanDrawing } from './PlanDrawing'

interface ZoneState {
  zone: Zone
  available: number
  capacity: number
  level: ReturnType<typeof availabilityLevel>
}

function useZoneStates(event: EventDetail, availability: ZoneAvailability[]): ZoneState[] {
  const byZone = new Map(availability.map((a) => [a.zoneId, a]))
  return event.zones.map((zone) => {
    const { available = 0, capacity = 0 } = byZone.get(zone.id) ?? {}
    return { zone, available, capacity, level: availabilityLevel(available, capacity) }
  })
}

function useZoneLabel() {
  const { t, price } = useI18n()
  return ({ zone, available, level }: ZoneState, recommended: boolean) => [
    zone.name,
    price(zone.price),
    level === 'soldOut' ? t('plan.soldOut') : t('plan.left', { count: available }),
    recommended ? t('plan.recommended') : null,
  ].filter(Boolean).join(', ')
}

/** A little colour even with one seat left, so it never looks sold out. */
const fillOf = ({ available, capacity }: ZoneState) => Math.max(0.08, Math.min(1, available / Math.max(1, capacity)))

/** Each section says how many seats are free and is filled in proportion. */
function PlanView({ event, states, bands, recommendedZone, onPick }: {
  event: EventDetail; states: ZoneState[]; bands: PriceBand[]; recommendedZone?: number; onPick: (zone: Zone) => void
}) {
  const { t, price } = useI18n()
  const label = useZoneLabel()
  const [active, setActive] = useState<string | null>(null)
  const byName = new Map(states.map((s) => [s.zone.name, s]))
  const pointed = active ? byName.get(active) : undefined
  const zones = new Map(states.map((state) => {
    const soldOut = state.level === 'soldOut'
    const recommended = state.zone.id === recommendedZone
    return [state.zone.name, {
      tone: toneOf(bands, state.zone.price), share: fillOf(state), figure: String(state.available),
      label: label(state, recommended), empty: soldOut, disabled: soldOut, recommended,
    }]
  }))
  return (
    <div className="venue-plan">
      <PlanDrawing type={event.venue.type} category={event.category} venueName={event.venue.name} zones={zones}
        onActive={setActive} onPick={(name) => onPick(byName.get(name)!.zone)} />
      <p className="venue-plan__pointed" aria-hidden="true">
        {pointed
          ? `${pointed.zone.name} · ${price(pointed.zone.price)} · ${pointed.level === 'soldOut' ? t('plan.soldOutShort') : t('plan.leftShort', { count: pointed.available })}`
          : t('plan.howToRead')}
      </p>
    </div>
  )
}

function ListView({ states, recommendedZone, onPick }: { states: ZoneState[]; recommendedZone?: number; onPick: (zone: Zone) => void }) {
  const { t, price } = useI18n()
  const label = useZoneLabel()
  return (
    <ul className="zone-list" aria-label={t('plan.zones')}>
      {states.map((state) => (
        <li key={state.zone.id}>
          <button type="button" className={`zone-list__item zone-list__item--${state.level}`} disabled={state.level === 'soldOut'}
            aria-label={label(state, state.zone.id === recommendedZone)} onClick={() => onPick(state.zone)}>
            <span className="zone-list__name">
              {state.zone.id === recommendedZone && <Icon name="star" size={16} />}
              {state.zone.name}
            </span>
            <span className="zone-list__price">{price(state.zone.price)}</span>
            <span className="zone-list__left">
              {state.level === 'soldOut' ? t('plan.soldOutShort') : t('plan.leftShort', { count: state.available })}
            </span>
            <span className="meter" aria-hidden="true">
              <span style={{ width: `${(state.available / Math.max(1, state.capacity)) * 100}%` }} />
            </span>
          </button>
        </li>
      ))}
    </ul>
  )
}

/** Choose the zone: on the plan of the venue, or as a list (same zones, easier with a screen reader). */
export function VenuePicker({ event, availability, recommendedZone, onPick }: {
  event: EventDetail; availability: ZoneAvailability[]; recommendedZone?: number; onPick: (zone: Zone) => void
}) {
  const { t, price } = useI18n()
  const [view, setView] = useState<'plan' | 'list'>('plan')
  const states = useZoneStates(event, availability)
  const bands = priceBands(event.zones)
  return (
    <div className="venue-picker">
      <div className="venue-picker__bar">
        <p className="venue-picker__hint">{t('plan.pick')}</p>
        <fieldset className="segmented segmented--small">
          <legend className="visually-hidden">{t('plan.view')}</legend>
          <label><input type="radio" name="view" checked={view === 'plan'} onChange={() => setView('plan')} /><span>{t('plan.plan')}</span></label>
          <label><input type="radio" name="view" checked={view === 'list'} onChange={() => setView('list')} /><span>{t('plan.list')}</span></label>
        </fieldset>
      </div>
      {view === 'plan'
        ? <PlanView event={event} states={states} bands={bands} recommendedZone={recommendedZone} onPick={onPick} />
        : <ListView states={states} recommendedZone={recommendedZone} onPick={onPick} />}
      <ul className="legend legend--plan" aria-hidden="true">
        {bands.map((band) => (
          <li key={band.tone}>
            <span className={`swatch swatch--${band.tone}`} />
            {band.min === band.max ? price(band.max) : `${price(band.min)} – ${price(band.max)}`}
          </li>
        ))}
        <li><span className="swatch swatch--soldOut" />{t('plan.legendSoldOut')}</li>
      </ul>
    </div>
  )
}
