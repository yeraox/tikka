import { useLayoutEffect, useRef, type CSSProperties } from 'react'
import type { Seat } from '../../api/types'
import { useI18n } from '../../app/I18nProvider'
import { SeatGlyph, type SeatLook } from './SeatGlyph'

function lookOf(seat: Seat, selected: boolean, recommended: boolean, companionIds: Set<number>): SeatLook {
  if (selected) return 'selected'
  if (seat.status !== 'FREE') return 'taken'
  if (recommended) return 'recommended'
  if (seat.accessible) return 'accessible'
  if (companionIds.has(seat.id)) return 'companion'
  return 'free'
}

/** Sizes of the map in pixels, the same as in pages.css: the box of a turned map has to be worked out. */
const SEAT = 36
const ROW = 42
const GAP = 2
const LABEL = 20
const AISLE = 14

/** The box that holds the rows once turned. */
function boxOf(rows: Seat[][], turn: number) {
  const angle = (turn * Math.PI) / 180
  const [cos, sin] = [Math.abs(Math.cos(angle)), Math.abs(Math.sin(angle))]
  const widthOf = (row: Seat[]) => 2 * (LABEL + GAP) + row.length * (SEAT + GAP) + AISLE * row.filter((s, i) => i > 0 && s.block !== row[i - 1].block).length
  const width = Math.max(180, ...rows.map(widthOf))
  // What is written on the stage stays upright: across the bar it needs more room.
  const stage = 40 + Math.round(sin * 70)
  const height = rows.length * (ROW + GAP) + stage
  return { width, height, stage, outer: { width: Math.ceil(width * cos + height * sin), height: Math.ceil(width * sin + height * cos) } }
}

/**
 * One zone at a time, by rows, with an aisle wherever the block of the row changes. The rows turn as
 * those of the section in the venue, with the stage on the side where it is, but letters and numbers stay upright. Every seat is a real button with a full accessible name,
 * so the map works with a keyboard and a screen reader; without `onToggle` it is only to look at.
 */
export function SeatMap({ zoneName, seats, selected, recommended = [], facing, turn = 0, stageSide = 0, onToggle }: {
  zoneName: string; facing?: string; turn?: number; stageSide?: number; seats: Seat[]; selected: number[]; recommended?: number[]; onToggle?: (seat: Seat) => void
}) {
  const { t } = useI18n()
  const companionIds = new Set(seats.map((s) => s.companionSeatId).filter((id): id is number => id !== null))
  const rows = new Map<string, Seat[]>()
  for (const seat of [...seats].sort((a, b) => a.row.localeCompare(b.row) || a.number - b.number)) {
    rows.set(seat.row, [...(rows.get(seat.row) ?? []), seat])
  }
  const box = boxOf([...rows.values()], turn)
  const map = useRef<HTMLDivElement>(null)
  // Where it does not fit, it starts in the middle: turned, its left edge is empty.
  useLayoutEffect(() => {
    if (map.current) map.current.scrollLeft = (map.current.scrollWidth - map.current.clientWidth) / 2
  }, [zoneName, turn])

  return (
    <div ref={map} className="seat-map" role="group" aria-label={t('seats.mapOf', { zone: zoneName })} style={{ '--turn': `${turn}deg` } as CSSProperties}>
      <div className="seat-map__box" style={box.outer}>
        <div className="seat-map__turn" style={{ width: box.width, height: box.height, gridTemplateRows: `${box.stage}px` }}>
          <div className="seat-map__stage" style={{ '--side': (1 + stageSide) / 2 } as CSSProperties} aria-hidden="true"><span className="upright">{facing ?? t('seats.stage')}</span></div>
          {[...rows].map(([row, rowSeats]) => (
            <div key={row} className="seat-row">
              <span className="seat-row__label upright" aria-hidden="true">{row}</span>
              {rowSeats.map((seat, index) => {
                const isSelected = selected.includes(seat.id)
                const isRecommended = recommended.includes(seat.id) && seat.status === 'FREE'
                const look = lookOf(seat, isSelected, isRecommended, companionIds)
                const state = [
                  isSelected ? t('state.selected') : seat.status !== 'FREE' ? t('state.taken')
                    : isRecommended ? t('state.recommended') : t('state.free'),
                  seat.accessible ? t('state.accessible') : companionIds.has(seat.id) ? t('state.companion') : null,
                ].filter(Boolean).join(', ')
                const name = t('seats.seatName', { zone: zoneName, row: seat.row, number: seat.number, state })
                const className = `seat ${index > 0 && seat.block !== rowSeats[index - 1].block ? 'seat--after-aisle' : ''}`
                const drawing = <><SeatGlyph look={look} size={26} /><span className="seat__number upright" aria-hidden="true">{seat.number}</span></>
                return onToggle ? (
                  <button key={seat.id} type="button" className={className} aria-pressed={isSelected} disabled={seat.status !== 'FREE' && !isSelected}
                    aria-label={name} onClick={() => onToggle(seat)}>{drawing}</button>
                ) : <span key={seat.id} className={className} role="img" aria-label={name}>{drawing}</span>
              })}
              <span className="seat-row__label upright" aria-hidden="true">{row}</span>
            </div>
          ))}
        </div>
      </div>
    </div>
  )
}

export function SeatLegend({ short }: { short?: boolean }) {
  const { t } = useI18n()
  const items: [SeatLook, string][] = [
    ['free', t('seats.free')], ['taken', t('seats.taken')], ['selected', t(short ? 'seats.yours' : 'seats.selected')],
    ...(short ? [] : [['recommended', t('seats.recommendedSeat')], ['accessible', t('seats.accessibleSeat')], ['companion', t('seats.companion')]] as [SeatLook, string][]),
  ]
  return (
    <ul className="legend" aria-label={t('seats.legend')}>
      {items.map(([look, label]) => (
        <li key={look}><SeatGlyph look={look} size={22} />{label}</li>
      ))}
    </ul>
  )
}
