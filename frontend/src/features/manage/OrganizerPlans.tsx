import { useState } from 'react'
import { organizer } from '../../api/endpoints'
import type { Category, ManagedEvent, Venue } from '../../api/types'
import { useI18n } from '../../app/I18nProvider'
import { ErrorState, Loading } from '../../components/StateMessage'
import { useQuery } from '../../hooks/useQuery'
import { priceBands, toneOf, zoneGroups } from '../../lib/zones'
import { PlanDrawing } from '../seats/PlanDrawing'

/** The plan next to the prices: each section with its own; choosing one goes to its price. */
export function PricePlan({ venue, category, prices, active, onActive, onPick }: {
  venue: Venue; category: Category; prices: Map<string, string>; active: string | null
  onActive: (zone: string | null) => void; onPick: (zone: string) => void
}) {
  const { t, price } = useI18n()
  const priced = [...prices.values()].filter((p) => Number(p) > 0).map((p) => ({ price: p }))
  const bands = priceBands(priced)
  const zones = new Map([...prices].map(([name, value]) => {
    const amount = Number(value)
    const set = amount > 0
    return [name, {
      tone: set ? toneOf(bands, amount) : 'indigo' as const, share: 1, empty: !set,
      figure: set ? String(Math.round(amount)) : '—', label: `${name}, ${set ? price(amount) : t('org.notForSale')}`,
    }]
  }))
  return (
    <div className="venue-plan price-plan">
      <PlanDrawing type={venue.type} category={category} venueName={venue.name} zones={zones} active={active} onActive={onActive} onPick={onPick} />
      <p className="venue-plan__pointed" aria-hidden="true">{active ? zones.get(active)?.label : t('org.planHint')}</p>
    </div>
  )
}

/** What each zone has sold, all dates together or one by one. */
export function SalesByZone({ event, venue }: { event: ManagedEvent; venue?: Venue }) {
  const { t, price, date, error } = useI18n()
  const [chosen, setChosen] = useState(0)
  const query = useQuery((signal) => organizer.sales(event.id, signal), [event.id])
  const functions = event.functions ?? []

  if (query.status === 'error') return <ErrorState message={error(query.error.code)} onRetry={query.reload} />
  if (!query.data) return <Loading />
  const rows = query.data.filter((r) => !chosen || r.functionId === chosen)
  const totals = event.zones.map((zone) => {
    const own = rows.filter((r) => r.zoneId === zone.zoneId)
    const sum = (of: (row: (typeof own)[number]) => number) => own.reduce((total, row) => total + of(row), 0)
    return { zone, sold: sum((r) => r.sold), capacity: sum((r) => r.capacity), cents: sum((r) => Math.round(Number(r.revenue) * 100)) }
  })
  const share = (sold: number, capacity: number) => (capacity > 0 ? sold / capacity : 0)
  const drawn = new Map(totals.map(({ zone, sold, capacity }) => [zone.zoneName, {
    tone: 'teal' as const, share: share(sold, capacity), figure: `${Math.round(share(sold, capacity) * 100)}%`,
    label: `${zone.zoneName}, ${t('org.soldOf', { sold, capacity })}`,
  }]))
  const groups = zoneGroups(event.zones.map((z) => ({ id: z.zoneId, name: z.zoneName, type: z.type, price: z.price })),
    totals.map(({ sold, capacity }) => ({ available: sold, capacity })))
  const centsOf = (group: string) => totals.filter(({ zone }) => zone.zoneName === group || zone.zoneName.replace(/ \d+$/, '') === group).reduce((sum, { cents }) => sum + cents, 0)

  return (
    <section className="card" aria-label={t('org.salesByZone')}>
      <header className="manage__header">
        <h2 className="h3">{t('org.salesByZone')}</h2>
        {functions.length > 1 && (
          <div className="field field--inline">
            <label htmlFor="sales-date">{t('org.date')}</label>
            <select id="sales-date" value={chosen} onChange={(e) => setChosen(Number(e.target.value))}>
              <option value={0}>{t('org.allDates')}</option>
              {functions.map((f) => <option key={f.id} value={f.id}>{date(f.startsAt)}</option>)}
            </select>
          </div>
        )}
      </header>
      {venue && (
        <div className="venue-plan">
          <PlanDrawing type={venue.type} category={event.category} venueName={venue.name} zones={drawn} />
          <p className="venue-plan__pointed" aria-hidden="true">{t('org.salesPlanHint')}</p>
        </div>
      )}
      <table className="table table--cards">
        <thead><tr><th scope="col">{t('org.zone')}</th><th scope="col" className="num">{t('org.soldTickets')}</th><th scope="col" className="num">{t('org.revenue')}</th></tr></thead>
        <tbody>
          {groups.map((g) => (
            <tr key={g.name}>
              <th scope="row">{g.name}</th>
              <td className="num" data-label={t('org.soldTickets')}>{t('org.soldOf', { sold: g.available, capacity: g.capacity })}</td>
              <td className="num" data-label={t('org.revenue')}>{price(centsOf(g.name) / 100)}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </section>
  )
}
