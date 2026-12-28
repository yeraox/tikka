import { useState } from 'react'
import type { EventDetail, Zone, ZoneAvailability } from '../../api/types'
import { useI18n } from '../../app/I18nProvider'
import { Icon } from '../../components/Icon'
import { useMediaQuery } from '../../hooks/useMediaQuery'
import { hitArea, planFor, type Decor, type Point } from '../../lib/venuePlans'
import { availabilityLevel, priceBands, toneOf, type PriceBand } from '../../lib/zones'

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

/** A little colour even with one seat left, so it never looks sold out. */
const fillOf = ({ available, capacity }: ZoneState) => Math.max(0.08, Math.min(1, available / Math.max(1, capacity)))

function DecorShape({ kind, box: [x, y, w, h], points }: Decor) {
  const { t } = useI18n()
  const middle = [x + w / 2, y + h / 2]
  if (kind === 'stage') {
    return (
      <g className="venue-plan__stage">
        <rect x={x} y={y} width={w} height={h} rx={5} />
        <text x={middle[0]} y={middle[1]} fontSize={12}>{t('seats.stage')}</text>
      </g>
    )
  }
  if (kind === 'ring') {
    return (
      <g className="venue-plan__floor">
        <circle cx={middle[0]} cy={middle[1]} r={w / 2} />
        <text x={middle[0]} y={middle[1]} fontSize={14}>{t('plan.floor')}</text>
      </g>
    )
  }
  if (kind === 'bars') {
    return (
      <g className="venue-plan__floor">
        <polygon points={pointsOf(points ?? [])} />
        <text transform={`translate(${middle[0]} ${middle[1]}) rotate(-64)`} fontSize={12.5}>{t('plan.bars')}</text>
      </g>
    )
  }
  const upright = h > w
  return (
    <g className="venue-plan__pitch">
      <rect x={x} y={y} width={w} height={h} rx={3} />
      <path d={upright ? `M${x} ${middle[1]}h${w}` : `M${middle[0]} ${y}v${h}`} />
      <circle cx={middle[0]} cy={middle[1]} r={24} />
      <path d={upright
        ? `M${x + w * 0.27} ${y}v24h${w * 0.46}v-24M${x + w * 0.27} ${y + h}v-24h${w * 0.46}v24`
        : `M${x} ${y + h * 0.27}h24v${h * 0.46}h-24M${x + w} ${y + h * 0.27}h-24v${h * 0.46}h24`} />
      <text x={middle[0]} y={middle[1]} fontSize={12}>{t('plan.pitch')}</text>
    </g>
  )
}

/**
 * The venue seen from above, drawn with the real shape of its kind (stadium, arena, theatre, club, festival). Each section
 * says how many seats are free and is filled in proportion; its hue is its price. Sections of the venue that this
 * event does not sell are drawn but cannot be chosen.
 */
function PlanView({ event, states, bands, recommendedZone, onPick }: {
  event: EventDetail; states: ZoneState[]; bands: PriceBand[]; recommendedZone?: number; onPick: (zone: Zone) => void
}) {
  const { t, price } = useI18n()
  const narrow = useMediaQuery('(max-width: 640px)')
  const label = useZoneLabel()
  const [active, setActive] = useState<string | null>(null)
  const plan = planFor(event.venue.type, states.map((s) => s.zone.name), narrow)
  const byName = new Map(states.map((s) => [s.zone.name, s]))
  const pointed = active ? byName.get(active) : undefined

  return (
    <div className="venue-plan" role="group" aria-label={t('plan.of', { venue: event.venue.name })}>
      <div className="venue-plan__box"
        style={{ aspectRatio: `${plan.width} / ${plan.height}`, width: `min(100%, ${((52 * plan.width) / plan.height).toFixed(1)}vh)` }}>
        <svg viewBox={`0 0 ${plan.width} ${plan.height}`} aria-hidden="true" focusable="false">
          {plan.decor.map((d) => <DecorShape key={d.kind} {...d} />)}
          {plan.sections.map((section) => {
            const state = byName.get(section.name)
            const [x, y] = section.label
            if (!state) return <polygon key={section.name} className="venue-plan__closed" points={pointsOf(section.points)} />
            const soldOut = state.level === 'soldOut'
            const marks = [soldOut && 'is-sold-out', active === section.name && 'is-active', state.zone.id === recommendedZone && 'is-recommended']
            // On phones a ring section only has room for its number of free seats; its name is read on touching it.
            const caption = section.code ? (narrow ? null : section.code) : section.name
            const size = section.code ? 15 : 22
            return (
              <g key={section.name} className={['venue-plan__section', `venue-plan__section--${toneOf(bands, state.zone.price)}`, ...marks].filter(Boolean).join(' ')}>
                <polygon className="venue-plan__shape" points={pointsOf(section.points)} />
                {!soldOut && <polygon className="venue-plan__level" points={pointsOf(section.level(fillOf(state)))} />}
                <polygon className="venue-plan__edge" points={pointsOf(section.points)} />
                <text x={x} y={caption ? y + size * (section.code ? 0.45 : -0.35) : y} fontSize={size} className="venue-plan__free">{state.available}</text>
                {caption && (
                  <text x={x} y={section.code ? y - size * 0.55 : y + size * 0.5} fontSize={section.code ? 10.5 : 13} className="venue-plan__caption">{caption}</text>
                )}
              </g>
            )
          })}
        </svg>
        {plan.sections.map((section) => {
          const state = byName.get(section.name)
          if (!state) return null
          const { left, top, width, height, clipPath } = hitArea(plan, section.points)
          return (
            <button
              key={section.name}
              type="button"
              className="venue-plan__hit"
              style={{ left: `${left}%`, top: `${top}%`, width: `${width}%`, height: `${height}%`, clipPath }}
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
