import { useState } from 'react'
import type { EventDetail, Zone, ZoneAvailability } from '../../api/types'
import { useI18n } from '../../app/I18nProvider'
import { Icon } from '../../components/Icon'
import { useMediaQuery } from '../../hooks/useMediaQuery'
import { clipPath, planFor, type Point } from '../../lib/venuePlans'
import { availabilityLevel } from '../../lib/zones'

/** Tall, thin sections (the side stands of an upright stadium) get their label turned to read along them. */
function turned(points: Point[]): boolean {
  const xs = points.map((p) => p[0])
  const ys = points.map((p) => p[1])
  return Math.max(...ys) - Math.min(...ys) > 1.8 * (Math.max(...xs) - Math.min(...xs))
}

const pointsOf = (points: Point[]) => points.map(([x, y]) => `${x.toFixed(2)},${y.toFixed(2)}`).join(' ')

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

/**
 * The venue seen from above, drawn with the real shape of its kind (stadium, arena, theatre, club). Each zone on
 * sale is a button; sections of the venue that this event does not sell are drawn but cannot be chosen.
 */
function PlanView({ event, states, recommendedZone, onPick }: {
  event: EventDetail; states: ZoneState[]; recommendedZone?: number; onPick: (zone: Zone) => void
}) {
  const { t } = useI18n()
  const narrow = useMediaQuery('(max-width: 640px)')
  const label = useZoneLabel()
  const [active, setActive] = useState<string | null>(null)
  const plan = planFor(event.venue.type, states.map((s) => s.zone.name), narrow)
  const byName = new Map(states.map((s) => [s.zone.name, s]))
  const unit = Math.min(plan.width, plan.height) / 100

  return (
    <div className="venue-plan" role="group" aria-label={t('plan.of', { venue: event.venue.name })}>
      <div className="venue-plan__box"
        style={{ aspectRatio: `${plan.width} / ${plan.height}`, width: `min(100%, ${((52 * plan.width) / plan.height).toFixed(1)}vh)` }}>
        <svg viewBox={`0 0 ${plan.width} ${plan.height}`} aria-hidden="true" focusable="false">
          {plan.decor.map((d) => (
            <g key={d.kind} className={`venue-plan__decor venue-plan__decor--${d.kind}`}>
              <polygon points={pointsOf(d.points)} />
              {d.kind === 'stage' && (
                <text x={d.label[0]} y={d.label[1]} fontSize={4 * unit}>{t('seats.stage')}</text>
              )}
            </g>
          ))}
          {plan.sections.map((section) => {
            const state = byName.get(section.name)
            const cls = state ? `venue-plan__section--${state.level}` : 'venue-plan__section--closed'
            return (
              <g key={section.name}
                className={`venue-plan__section ${cls} ${active === section.name ? 'is-active' : ''} ${state && state.zone.id === recommendedZone ? 'is-recommended' : ''}`}>
                <polygon points={pointsOf(section.points)} />
                <g transform={turned(section.points) ? `rotate(-90 ${section.label[0]} ${section.label[1]})` : undefined}>
                <text x={section.label[0]} y={section.label[1] - 1.7 * unit} fontSize={3.6 * unit} className="venue-plan__name">
                  {section.name}
                </text>
                <text x={section.label[0]} y={section.label[1] + 2.3 * unit} fontSize={2.9 * unit} className="venue-plan__count">
                  {state ? (state.level === 'soldOut' ? t('plan.soldOutShort') : t('plan.leftShort', { count: state.available })) : t('plan.closed')}
                </text>
                </g>
              </g>
            )
          })}
        </svg>
        {plan.sections.map((section) => {
          const state = byName.get(section.name)
          if (!state) return null
          return (
            <button
              key={section.name}
              type="button"
              className="venue-plan__hit"
              style={{ clipPath: clipPath(plan, section.points) }}
              disabled={state.level === 'soldOut'}
              aria-label={label(state, state.zone.id === recommendedZone)}
              onPointerEnter={() => setActive(section.name)}
              onPointerLeave={() => setActive(null)}
              onFocus={() => setActive(section.name)}
              onBlur={() => setActive(null)}
              onClick={() => onPick(state.zone)}
            />
          )
        })}
      </div>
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
  const { t } = useI18n()
  const [view, setView] = useState<'plan' | 'list'>('plan')
  const states = useZoneStates(event, availability)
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
        ? <PlanView event={event} states={states} recommendedZone={recommendedZone} onPick={onPick} />
        : <ListView states={states} recommendedZone={recommendedZone} onPick={onPick} />}
      <ul className="legend legend--plan" aria-hidden="true">
        <li><span className="swatch swatch--available" />{t('plan.legendAvailable')}</li>
        <li><span className="swatch swatch--few" />{t('plan.legendFew')}</li>
        <li><span className="swatch swatch--soldOut" />{t('plan.legendSoldOut')}</li>
      </ul>
    </div>
  )
}
