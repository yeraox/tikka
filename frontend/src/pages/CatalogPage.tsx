import { useDeferredValue, useId, useState } from 'react'
import { useSearchParams } from 'react-router'
import { catalog } from '../api/endpoints'
import { CATEGORIES, VENUE_TYPES } from '../api/types'
import { useI18n } from '../app/I18nProvider'
import { Button } from '../components/Button'
import { Icon } from '../components/Icon'
import { EmptyState, ErrorState, Loading } from '../components/StateMessage'
import { EventCard } from '../features/catalog/EventCard'
import { ORDERS, STATES, choose, filtersOf } from '../features/catalog/filters'
import { useDocumentTitle } from '../hooks/useDocumentTitle'
import { useNow } from '../hooks/useNow'
import { useQuery } from '../hooks/useQuery'

/** A row of toggle chips: pressing one again clears it. */
function FilterChips<T extends string>({ label, options, value, onChange, text }: {
  label: string; options: T[]; value: T | null; onChange: (value: T | null) => void; text: (option: T) => string
}) {
  return (
    <div className="filter" role="group" aria-label={label}>
      {options.map((option) => (
        <button key={option} type="button" className="chip chip--filter" aria-pressed={value === option}
          onClick={() => onChange(value === option ? null : option)}>
          {text(option)}
        </button>
      ))}
    </div>
  )
}

export default function CatalogPage() {
  const { t, price, lang } = useI18n()
  useDocumentTitle(t('catalog.title'))
  const cards = useQuery(catalog.list, [])
  const now = useNow(30_000)
  const [params, setParams] = useSearchParams()
  const filters = filtersOf(params)
  const [open, setOpen] = useState(false)
  const panel = useId()
  const set = (key: string, value: string | null) => setParams((now) => {
    if (value) now.set(key, value)
    else now.delete(key)
    return now
  }, { replace: true })
  const text = useDeferredValue(filters.text)
  const visible = choose(cards.data ?? [], { ...filters, text })
  const day = (value: string) => new Intl.DateTimeFormat(lang === 'es' ? 'es-ES' : 'en-GB', { timeZone: 'UTC', day: 'numeric', month: 'short', year: 'numeric' }).format(new Date(`${value}T00:00Z`))
  /** Those of the panel, which may be closed: each one is seen and can be taken away. */
  const active = [
    filters.venue && { key: 'recinto', label: t(`venueTypes.${filters.venue}`) },
    filters.state && { key: 'estado', label: t(`catalog.state.${filters.state}`) },
    filters.from && { key: 'desde', label: t('catalog.fromDay', { date: day(filters.from) }) },
    filters.to && { key: 'hasta', label: t('catalog.toDay', { date: day(filters.to) }) },
    filters.price && { key: 'precio', label: t('catalog.upTo', { price: price(filters.price) }) },
  ].filter((f) => !!f)
  const filtered = text.trim() !== '' || filters.category !== null || active.length > 0
  const clear = () => setParams({}, { replace: true })

  return (
    <section className="page catalog">
      <header className="catalog__header">
        <h1 className="page__title">{t('catalog.title')}</h1>
        <div className="catalog__tools">
          <div className="catalog__search">
            <label className="search">
              <Icon name="search" />
              <span className="visually-hidden">{t('catalog.search')}</span>
              <input type="search" placeholder={t('catalog.search')} value={filters.text} onChange={(e) => set('buscar', e.target.value)} />
            </label>
            <Button variant="secondary" aria-expanded={open} aria-controls={panel} onClick={() => setOpen((o) => !o)}>
              <Icon name="sliders" size={18} />{t('catalog.filters')}
            </Button>
          </div>
          <FilterChips label={t('catalog.byCategory')} options={CATEGORIES} value={filters.category} onChange={(c) => set('categoria', c)}
            text={(c) => t(`category.${c}`)} />
        </div>
      </header>
      <div id={panel} className="card filter-panel" hidden={!open}>
        <FilterChips label={t('catalog.byVenue')} options={VENUE_TYPES} value={filters.venue} onChange={(v) => set('recinto', v)}
          text={(v) => t(`venueTypes.${v}`)} />
        <div className="form__row">
          <div className="field">
            <label htmlFor="f-state">{t('org.status')}</label>
            <select id="f-state" value={filters.state ?? ''} onChange={(e) => set('estado', e.target.value)}>
              <option value="">{t('catalog.any')}</option>
              {STATES.map((s) => <option key={s} value={s}>{t(`catalog.state.${s}`)}</option>)}
            </select>
          </div>
          <div className="field">
            <label htmlFor="f-from">{t('catalog.since')}</label>
            <input id="f-from" type="date" value={filters.from ?? ''} max={filters.to ?? undefined} onChange={(e) => set('desde', e.target.value)} />
          </div>
          <div className="field">
            <label htmlFor="f-to">{t('catalog.until')}</label>
            <input id="f-to" type="date" value={filters.to ?? ''} min={filters.from ?? undefined} onChange={(e) => set('hasta', e.target.value)} />
          </div>
          <div className="field">
            <label htmlFor="f-price">{t('catalog.maxPrice')}</label>
            <input id="f-price" type="number" min={1} inputMode="numeric" value={params.get('precio') ?? ''} onChange={(e) => set('precio', e.target.value)} />
          </div>
          <div className="field">
            <label htmlFor="f-order">{t('catalog.order')}</label>
            <select id="f-order" value={filters.order} onChange={(e) => set('orden', e.target.value === 'fecha' ? null : e.target.value)}>
              {ORDERS.map((o) => <option key={o} value={o}>{t(`catalog.order.${o}`)}</option>)}
            </select>
          </div>
        </div>
      </div>
      {active.length > 0 && (
        <ul className="chips">
          {active.map(({ key, label }) => (
            <li key={key}>
              <button type="button" className="chip" aria-label={t('catalog.removeFilter', { filter: label })} onClick={() => set(key, null)}>{label}<Icon name="close" size={16} /></button>
            </li>
          ))}
        </ul>
      )}
      {cards.status === 'loading' && !cards.data && <Loading />}
      {cards.status === 'error' && <ErrorState message={t('catalog.error')} onRetry={cards.reload} />}
      {cards.data && cards.data.length === 0 && <EmptyState icon="ticket" title={t('catalog.empty')} />}
      {cards.data && cards.data.length > 0 && visible.length === 0 && filtered && (
        <div className="state">
          <Icon name="search" size={28} className="state__icon" />
          <p className="state__title">{t('catalog.noFit')}</p>
          <Button variant="secondary" onClick={clear}>{t('catalog.clear')}</Button>
        </div>
      )}
      {visible.length > 0 && (
        <ul className="event-grid" aria-label={t('catalog.title')}>
          {visible.map((card) => <EventCard key={card.id} card={card} now={now} />)}
        </ul>
      )}
    </section>
  )
}
