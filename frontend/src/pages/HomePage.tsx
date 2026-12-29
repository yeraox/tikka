import { useId, type ReactNode } from 'react'
import { catalog, orders } from '../api/endpoints'
import type { EventCard as Card, Ticket } from '../api/types'
import { useAuth } from '../app/AuthProvider'
import { useI18n } from '../app/I18nProvider'
import { ButtonLink } from '../components/Button'
import { EmptyState, ErrorState, Loading } from '../components/StateMessage'
import { EventCard } from '../features/catalog/EventCard'
import { purchaseSummary } from '../features/tickets/ticketText'
import { useDocumentTitle } from '../hooks/useDocumentTitle'
import { useNow } from '../hooks/useNow'
import { useQuery } from '../hooks/useQuery'
import { coverFor } from '../lib/covers'

const MOST = 6
const HOUR = 3_600_000

function Section({ title, children }: { title: string; children: ReactNode }) {
  const id = useId()
  return (
    <section aria-labelledby={id} className="home__section">
      <h2 id={id} className="h2">{title}</h2>
      {children}
    </section>
  )
}

function Cards({ title, cards, now }: { title: string; cards: Card[]; now: number }) {
  if (cards.length === 0) return null
  return <Section title={title}><ul className="event-grid">{cards.slice(0, MOST).map((card) => <EventCard key={card.id} card={card} now={now} />)}</ul></Section>
}

/** The soonest purchase, with how long is left. */
function NextTicket({ tickets, now }: { tickets: Ticket[]; now: number }) {
  const { t, date } = useI18n()
  const soonest = tickets.filter((x) => Date.parse(x.startsAt) > now).sort((a, b) => Date.parse(a.startsAt) - Date.parse(b.startsAt))[0]
  if (!soonest) return null
  const left = Date.parse(soonest.startsAt) - now
  const days = Math.floor(left / (24 * HOUR))
  const time = days > 0 ? t(days === 1 ? 'home.dayLeft' : 'home.daysLeft', { count: days })
    : t('home.hoursLeft', { time: `${Math.floor(left / HOUR)} h ${Math.floor((left % HOUR) / 60_000)} min` })
  return (
    <Section title={t('home.next')}>
      <div className="card next-ticket">
        <img src={coverFor(soonest.category, soonest.cover)} alt="" width={160} height={90} />
        <div className="grow">
          <p className="b">{soonest.eventName}</p>
          <p className="muted">{date(soonest.startsAt)}{soonest.venueName && ` · ${soonest.venueName}`}</p>
          <p>{purchaseSummary(tickets.filter((x) => x.orderId === soonest.orderId), t)}</p>
        </div>
        <p className="next-ticket__left b">{time}</p>
        <ButtonLink to={`/entradas/compra/${soonest.orderId}`} variant="secondary" size="sm">{t('order.seeTickets')}</ButtonLink>
      </div>
    </Section>
  )
}

export default function HomePage() {
  const { t } = useI18n()
  const { account } = useAuth()
  useDocumentTitle(undefined)
  const now = useNow(30_000)
  const cards = useQuery(catalog.list, [])
  const buyer = account?.role === 'BUYER'
  // Without them the home is the one of a visitor.
  const mine = useQuery((signal) => (buyer ? orders.tickets(signal) : Promise.resolve([])), [buyer])
  const tickets = mine.data ?? []

  const all = cards.data ?? []
  const onSale = all.filter((c) => c.saleState === 'ON_SALE')
  const soon = all.filter((c) => c.saleState === 'NOT_YET').sort((a, b) => Date.parse(a.saleOpensAt) - Date.parse(b.saleOpensAt))
  const liked = new Set(tickets.map((x) => x.category).filter(Boolean))
  const bought = new Set(tickets.map((x) => x.eventName))
  const recommended = [...onSale, ...soon].filter((c) => liked.has(c.category) && !bought.has(c.name))

  return (
    <div className="page home">
      <header className="home__header">
        <h1 className="page__title">{account?.displayName ? t('home.hello', { name: account.displayName }) : t('home.title')}</h1>
        <ButtonLink to="/eventos" variant="secondary">{t('home.all')}</ButtonLink>
      </header>
      <NextTicket tickets={tickets} now={now} />
      {cards.status === 'error' && <ErrorState message={t('catalog.error')} onRetry={cards.reload} />}
      {!cards.data && cards.status === 'loading' && <Loading />}
      {cards.data && onSale.length + soon.length === 0 && <EmptyState icon="ticket" title={t('catalog.empty')} />}
      <Cards title={t('home.onSale')} cards={onSale} now={now} />
      <Cards title={t('home.soon')} cards={soon} now={now} />
      <Cards title={t('home.liked')} cards={recommended} now={now} />
    </div>
  )
}
