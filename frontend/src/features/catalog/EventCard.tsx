import { Link } from 'react-router'
import type { EventCard as Card } from '../../api/types'
import { useI18n } from '../../app/I18nProvider'
import { Tag } from '../../components/Tag'
import { TicketShape } from '../../components/TicketShape'
import { useMediaQuery } from '../../hooks/useMediaQuery'
import { opensIn } from '../../lib/countdown'
import { coverFor } from '../../lib/covers'
import { dateBlock, formatEventDate, formatTime } from '../../lib/format'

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

export function EventCard({ card, now }: { card: Card; now: number }) {
  const { t, lang, price } = useI18n()
  const wide = useMediaQuery('(min-width: 900px)')
  const { day, month } = dateBlock(card.startsAt, lang)
  const over = card.saleState === 'SOLD_OUT' || card.saleState === 'CLOSED'
  return (
    <li>
      <TicketShape as={Link} to={`/eventos/${card.id}`} orientation="horizontal" at={wide ? 240 : 168} muted={over} className="event-card">
        <span className="event-card__cover">
          <img src={coverFor(card.category, card.cover)} alt="" width={1600} height={900} loading="lazy" />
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
            {(card.functions ?? 1) > 1 && <Tag tone="indigo" icon="calendar">{t('catalog.dates', { count: card.functions! })}</Tag>}
            {card.minPrice !== null && <span className="event-card__price">{t('catalog.from', { price: price(card.minPrice) })}</span>}
            <SaleState card={card} now={now} />
          </span>
        </span>
      </TicketShape>
    </li>
  )
}
