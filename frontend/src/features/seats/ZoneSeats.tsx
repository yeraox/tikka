import type { Category, Seat, VenueType } from '../../api/types'
import { useI18n } from '../../app/I18nProvider'
import { useMediaQuery } from '../../hooks/useMediaQuery'
import { facingOf, planFor, stageSideOf, turnOf } from '../../lib/venuePlans'
import { MiniPlan } from './PlanDrawing'
import { SeatLegend, SeatMap } from './SeatMap'

/** The seats of a zone as they are in the venue, with a small plan that says where the zone is. */
export function ZoneSeats({ venueType, category, zoneNames, zoneName, seats, selected, recommended, onToggle }: {
  venueType?: VenueType; category?: Category; zoneNames: string[]; zoneName: string; seats: Seat[]; selected: number[]
  recommended?: number[]; onToggle?: (seat: Seat) => void
}) {
  const { t } = useI18n()
  const narrow = useMediaQuery('(max-width: 640px)')
  const plan = planFor(venueType, zoneNames, narrow, category)
  const facing = { stage: 'seats.stage', pitch: 'seats.pitch', floor: 'plan.floor' } as const
  return (
    <div className="zone-seats">
      <div className="zone-seats__head">
        <SeatLegend short={!onToggle} />
        <MiniPlan plan={plan} section={zoneName} label={t('plan.here', { zone: zoneName })} />
      </div>
      <SeatMap zoneName={zoneName} facing={t(facing[facingOf(plan)])} turn={turnOf(plan, zoneName)} stageSide={stageSideOf(plan, zoneName)}
        seats={seats} selected={selected} recommended={recommended} onToggle={onToggle} />
    </div>
  )
}
