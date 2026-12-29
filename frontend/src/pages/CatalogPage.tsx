import { useDeferredValue, useState } from 'react'
import { Link } from 'react-router'
import { catalog } from '../api/endpoints'
import { CATEGORIES, VENUE_TYPES, type Category, type EventCard as Card, type VenueType } from '../api/types'
import { useI18n } from '../app/I18nProvider'
import { Button } from '../components/Button'
import { Icon } from '../components/Icon'
import { EmptyState, ErrorState, Loading } from '../components/StateMessage'
import { Tag } from '../components/Tag'
import { TicketShape } from '../components/TicketShape'
import { useDocumentTitle } from '../hooks/useDocumentTitle'
import { useMediaQuery } from '../hooks/useMediaQuery'
import { useNow } from '../hooks/useNow'
import { useQuery } from '../hooks/useQuery'
import { opensIn } from '../lib/countdown'
import { coverFor } from '../lib/covers'
import { dateBlock, formatEventDate, formatTime } from '../lib/format'

/** Without capitals or accents: "jardin" finds "El jardín de las luces". */
const plain = (text: string) => text.normalize('NFD').replace(/\p{M}/gu, '').toLowerCase()

function SaleState({ card, now }: { card: Card; now: number }) {
  const { t, lang } = useI18n()
  const until = opensIn(card.saleOpensAt, now)
  if (!until.open) {
    const hours = Number(until.hours)
    const label = until.days
      ? t('event.opensAt', { date: formatEventDate(card.saleOpensAt, lang) })
      : t('catalog.opensIn', { time: hours > 0 ? `${hours} h ${Number(until.minutes)} min` : `${Number(until.minutes)} min` })
    return <Tag tone="brass" icon="clock">{label}</Tag>
  }
  if (card.saleState === 'SOLD_OUT') return <Tag tone="muted" icon="ban">{t('catalog.soldOut')}</Tag>
  if (card.saleState === 'CLOSED' || Date.parse(card.saleClosesAt) <= now) return <Tag tone="muted" icon="ban">{t('event.closed')}</Tag>
  return <Tag tone="teal" icon="ticket">{t('catalog.onSale')}</Tag>
}

function EventCard({ card, now }: { card: Card; now: number }) {
  const { t, lang, price } = useI18n()
  const wide = useMediaQuery('(min-width: 900px)')
  const { day, month } = dateBlock(card.startsAt, lang)
  const over = card.saleState === 'SOLD_OUT' || card.saleState === 'CLOSED'
  return (
    <li>
      <TicketShape as={Link} to={`/eventos/${card.id}`} orientation="horizontal" at={wide ? 240 : 168} muted={over} className="event-card">
        <span className="event-card__cover">
          <img src={coverFor(card.category)} alt="" width={1600} height={900} loading="lazy" />
          <span className="event-card__date" aria-hidden="true">
            <span className="date-block__day">{day}</span>
            <span className="date-block__month">{month}</span>
          </span>
        </span>
        <span className="event-card__info">
          <span className="event-card__name">{card.name}</span>
          <span className="event-card__meta">
            <span className="visually-hidden">{formatEventDate(card.startsAt, lang)}, </span>
            {card.venue.name}
            {card.venue.type && <> · {t(`venueType.${card.venue.type}`)}</>} · {formatTime(card.startsAt, lang)}
          </span>
          <span className="event-card__foot">
            {card.minPrice !== null && <span className="event-card__price">{t('catalog.from', { price: price(card.minPrice) })}</span>}
            <SaleState card={card} now={now} />
          </span>
        </span>
      </TicketShape>
    </li>
  )
}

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
  const { t } = useI18n()
  useDocumentTitle(t('catalog.title'))
  const cards = useQuery(catalog.list, [])
  const now = useNow(30_000)
  const [query, setQuery] = useState('')
  const [category, setCategory] = useState<Category | null>(null)
  const [venueType, setVenueType] = useState<VenueType | null>(null)
  const deferred = useDeferredValue(plain(query.trim()))

  const visible = (cards.data ?? []).filter((c) =>
    (!deferred || plain(c.name).includes(deferred) || plain(c.venue.name).includes(deferred))
    && (!category || (c.category ?? 'OTHER') === category)
    && (!venueType || c.venue.type === venueType))
  const filtered = deferred !== '' || category !== null || venueType !== null
  const clear = () => {
    setQuery('')
    setCategory(null)
    setVenueType(null)
  }

  return (
    <section className="page catalog">
      <header className="catalog__header">
        <h1 className="page__title">{t('catalog.title')}</h1>
        <div className="catalog__tools">
          <label className="search">
            <Icon name="search" />
            <span className="visually-hidden">{t('catalog.search')}</span>
            <input type="search" placeholder={t('catalog.search')} value={query} onChange={(e) => setQuery(e.target.value)} />
          </label>
          <FilterChips label={t('catalog.byCategory')} options={CATEGORIES} value={category} onChange={setCategory}
            text={(c) => t(`category.${c}`)} />
          <FilterChips label={t('catalog.byVenue')} options={VENUE_TYPES} value={venueType} onChange={setVenueType}
            text={(v) => t(`venueTypes.${v}`)} />
        </div>
      </header>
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
