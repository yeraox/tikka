import { useState } from 'react'
import type { Category, VenueType } from '../../api/types'
import { useI18n } from '../../app/I18nProvider'
import { useMediaQuery } from '../../hooks/useMediaQuery'
import { hitArea, planFor, type Decor, type Plan, type Point } from '../../lib/venuePlans'
import type { ZoneTone } from '../../lib/zones'

const pointsOf = (points: Point[]) => points.map(([x, y]) => `${x.toFixed(2)},${y.toFixed(2)}`).join(' ')

/** How a zone looks on the plan. */
export interface DrawnZone {
  tone: ZoneTone
  /** How much of the section is filled, from 0 to 1. */
  share: number
  /** What is written in the middle of the section. */
  figure: string
  /** What its button says to a screen reader. */
  label: string
  empty?: boolean
  recommended?: boolean
  disabled?: boolean
}

function DecorShape({ kind, box: [x, y, w, h], points }: Decor) {
  const { t } = useI18n()
  const middle = [x + w / 2, y + h / 2]
  if (kind === 'stage') {
    return (
      <g className="venue-plan__stage">
        <rect x={x} y={y} width={w} height={h} rx={5} />
        <text transform={`translate(${middle[0]} ${middle[1]})${h > w ? ' rotate(-90)' : ''}`} fontSize={12}>{t('seats.stage')}</text>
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
 * is filled as much as its zone says; its hue is its price. Sections of the venue that are not among the zones are drawn
 * but cannot be chosen.
 */
export function PlanDrawing({ type, category, venueName, zones, active: pointed, onActive, onPick }: {
  type?: VenueType
  category?: Category
  venueName: string
  zones: Map<string, DrawnZone>
  /** The zone pointed at from elsewhere on the page. */
  active?: string | null
  onActive?: (zone: string | null) => void
  onPick?: (zone: string) => void
}) {
  const { t } = useI18n()
  const narrow = useMediaQuery('(max-width: 640px)')
  const [own, setOwn] = useState<string | null>(null)
  const plan = planFor(type, [...zones.keys()], narrow, category)
  const active = own ?? pointed
  const point = (zone: string | null) => {
    setOwn(zone)
    onActive?.(zone)
  }
  return (
    <div role="group" aria-label={t('plan.of', { venue: venueName })} className="venue-plan__box"
      style={{ aspectRatio: `${plan.width} / ${plan.height}`, width: `min(100%, ${((52 * plan.width) / plan.height).toFixed(1)}vh)` }}>
      <svg viewBox={`0 0 ${plan.width} ${plan.height}`} aria-hidden="true" focusable="false">
        {plan.decor.map((d) => <DecorShape key={d.kind} {...d} />)}
        {plan.sections.map((section) => {
          const zone = zones.get(section.name)
          const [x, y] = section.label
          if (!zone) return <polygon key={section.name} className="venue-plan__closed" points={pointsOf(section.points)} />
          const marks = [zone.empty && 'is-sold-out', active === section.name && 'is-active', zone.recommended && 'is-recommended']
          // On phones a ring section only has room for its figure; its name is read on touching it.
          const caption = section.code ? (narrow ? null : section.code) : section.name
          const size = section.code ? (zone.figure.length > 3 ? 12 : 15) : 22
          return (
            <g key={section.name} className={['venue-plan__section', `venue-plan__section--${zone.tone}`, ...marks].filter(Boolean).join(' ')}>
              <polygon className="venue-plan__shape" points={pointsOf(section.points)} />
              {!zone.empty && <polygon className="venue-plan__level" points={pointsOf(section.level(Math.max(0, Math.min(1, zone.share))))} />}
              <polygon className="venue-plan__edge" points={pointsOf(section.points)} />
              <text x={x} y={caption ? y + size * (section.code ? 0.45 : -0.35) : y} fontSize={size} className="venue-plan__free">{zone.figure}</text>
              {caption && (
                <text x={x} y={section.code ? y - size * 0.55 : y + size * 0.5} fontSize={section.code ? 10.5 : 13} className="venue-plan__caption">{caption}</text>
              )}
            </g>
          )
        })}
      </svg>
      {plan.sections.map((section) => {
        const zone = zones.get(section.name)
        if (!zone) return null
        const { left, top, width, height, clipPath } = hitArea(plan, section.points)
        return (
          <button
            key={section.name}
            type="button"
            className="venue-plan__hit"
            style={{ left: `${left}%`, top: `${top}%`, width: `${width}%`, height: `${height}%`, clipPath }}
            disabled={zone.disabled}
            aria-label={zone.label}
            onPointerEnter={() => point(section.name)}
            onPointerLeave={() => point(null)}
            onFocus={() => point(section.name)}
            onBlur={() => point(null)}
            onClick={() => onPick?.(section.name)}
          />
        )
      })}
    </div>
  )
}

/** Where a section is, at a glance: the plan in small with that one filled. */
export function MiniPlan({ plan, section, label }: { plan: Plan; section: string; label: string }) {
  return (
    <svg className="mini-plan" viewBox={`0 0 ${plan.width} ${plan.height}`} role="img" aria-label={label}>
      {plan.decor.map(({ kind, box: [x, y, w, h], points }) => (kind === 'bars'
        ? <polygon key={kind} className="mini-plan__decor" points={pointsOf(points ?? [])} />
        : <rect key={kind} className={`mini-plan__decor ${kind === 'stage' ? 'mini-plan__stage' : ''}`} x={x} y={y} width={w} height={h} rx={kind === 'ring' ? w / 2 : 5} />))}
      {plan.sections.map((s) => (
        <polygon key={s.name} className={s.name === section ? 'mini-plan__here' : 'mini-plan__section'} points={pointsOf(s.points)} />
      ))}
    </svg>
  )
}
