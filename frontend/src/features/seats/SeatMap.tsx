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

/**
 * One zone at a time, by rows, with an aisle in the middle. Every seat is a real button with a full
 * accessible name, so the map works with a keyboard and a screen reader.
 */
export function SeatMap({ zoneName, seats, selected, recommended = [], facing, onToggle }: {
  zoneName: string; facing?: string; seats: Seat[]; selected: number[]; recommended?: number[]; onToggle: (seat: Seat) => void
}) {
  const { t } = useI18n()
  const companionIds = new Set(seats.map((s) => s.companionSeatId).filter((id): id is number => id !== null))
  const rows = new Map<string, Seat[]>()
  for (const seat of [...seats].sort((a, b) => a.row.localeCompare(b.row) || a.number - b.number)) {
    rows.set(seat.row, [...(rows.get(seat.row) ?? []), seat])
  }

  return (
    <div className="seat-map" role="group" aria-label={t('seats.mapOf', { zone: zoneName })}>
      <div className="seat-map__stage" aria-hidden="true">{facing ?? t('seats.stage')}</div>
      {[...rows].map(([row, rowSeats]) => {
        const aisle = Math.ceil(rowSeats.length / 2)
        return (
          <div key={row} className="seat-row">
            <span className="seat-row__label" aria-hidden="true">{row}</span>
            {rowSeats.map((seat, index) => {
              const isSelected = selected.includes(seat.id)
              const isRecommended = recommended.includes(seat.id) && seat.status === 'FREE'
              const look = lookOf(seat, isSelected, isRecommended, companionIds)
              const state = [
                isSelected ? t('state.selected') : seat.status !== 'FREE' ? t('state.taken')
                  : isRecommended ? t('state.recommended') : t('state.free'),
                seat.accessible ? t('state.accessible') : companionIds.has(seat.id) ? t('state.companion') : null,
              ].filter(Boolean).join(', ')
              return (
                <button
                  key={seat.id}
                  type="button"
                  className={`seat ${index === aisle ? 'seat--after-aisle' : ''}`}
                  aria-pressed={isSelected}
                  disabled={seat.status !== 'FREE' && !isSelected}
                  aria-label={t('seats.seatName', { zone: zoneName, row: seat.row, number: seat.number, state })}
                  onClick={() => onToggle(seat)}
                >
                  <SeatGlyph look={look} />
                </button>
              )
            })}
            <span className="seat-row__label" aria-hidden="true">{row}</span>
          </div>
        )
      })}
    </div>
  )
}

export function SeatLegend() {
  const { t } = useI18n()
  const items: [SeatLook, string][] = [
    ['free', t('seats.free')], ['taken', t('seats.taken')], ['selected', t('seats.selected')], ['recommended', t('seats.recommendedSeat')],
    ['accessible', t('seats.accessibleSeat')], ['companion', t('seats.companion')],
  ]
  return (
    <ul className="legend" aria-label={t('seats.legend')}>
      {items.map(([look, label]) => (
        <li key={look}><SeatGlyph look={look} size={22} />{label}</li>
      ))}
    </ul>
  )
}
