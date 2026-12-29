import { useId } from 'react'
import { Link } from 'react-router'
import { orders } from '../api/endpoints'
import { useI18n } from '../app/I18nProvider'
import { ButtonLink } from '../components/Button'
import { Icon } from '../components/Icon'
import { Plate } from '../components/Plate'
import { ErrorState, Loading } from '../components/StateMessage'
import { TicketShape } from '../components/TicketShape'
import { groupByEvent, groupByOrder, purchaseSummary } from '../features/tickets/ticketText'
import { useDocumentTitle } from '../hooks/useDocumentTitle'
import { useNow } from '../hooks/useNow'
import { useQuery } from '../hooks/useQuery'
import { dateBlock } from '../lib/format'
import type { Ticket } from '../api/types'

function EmptyTickets() {
  const { t } = useI18n()
  return (
    <div className="state">
      <svg className="empty-ticket" width="150" height="96" viewBox="0 0 150 96" aria-hidden="true">
        <path d="M12 8h126a4 4 0 0 1 4 4v22a14 14 0 0 0 0 28v22a4 4 0 0 1-4 4H12a4 4 0 0 1-4-4V62a14 14 0 0 0 0-28V12a4 4 0 0 1 4-4z" />
        <path className="empty-ticket__perforation" d="M104 12v72" />
        <circle className="empty-ticket__plate" cx="122" cy="48" r="8" />
      </svg>
      <h2 className="h2">{t('tickets.empty')}</h2>
      <p className="muted">{t('tickets.emptyText')}</p>
      <ButtonLink to="/eventos">{t('tickets.browse')}</ButtonLink>
    </div>
  )
}

/** The tickets bought together: one stub with the summary, and each code with its way to the QR. */
function Purchase({ tickets }: { tickets: Ticket[] }) {
  const { t, lang } = useI18n()
  const first = tickets[0]
  const { day, month } = dateBlock(first.startsAt, lang)
  const summary = purchaseSummary(tickets, t)
  return (
    <li>
      <TicketShape as="article" at={88} className="purchase" aria-label={`${first.eventName}, ${summary}`}>
        <span className="date-block" aria-hidden="true">
          <span className="date-block__day">{day}</span>
          <span className="date-block__month">{month}</span>
        </span>
        <div className="purchase__body">
          <p className="purchase__summary">{summary}</p>
          <ul className="purchase__codes">
            {tickets.map((ticket) => (
              <li key={ticket.code}>
                <Link to={`/entradas/${ticket.code}`} className="purchase__code">
                  <Plate size="dot" />
                  <span className="code">{ticket.code}</span>
                  {tickets.length > 1 && ticket.row !== null && (
                    <span className="muted">{ticket.row}{ticket.number}</span>
                  )}
                  <Icon name="chevron" size={16} />
                </Link>
              </li>
            ))}
          </ul>
          <Link to={`/entradas/compra/${first.orderId}`} className="purchase__all">{tickets.length > 1 ? t('tickets.together', { count: tickets.length }) : t('tickets.purchase')}</Link>
        </div>
      </TicketShape>
    </li>
  )
}

function Group({ name, when, tickets }: { name: string; when: string; tickets: Ticket[] }) {
  const id = useId()
  return (
    <section aria-labelledby={id} className="ticket-group">
      <h3 id={id} className="ticket-group__title"><span>{name}</span> <span className="muted">{when}</span></h3>
      <ul className="purchase-list">
        {groupByOrder(tickets).map((order) => <Purchase key={order.orderId} tickets={order.tickets} />)}
      </ul>
    </section>
  )
}

function Section({ title, groups }: { title: string; groups: ReturnType<typeof groupByEvent> }) {
  const { date } = useI18n()
  const id = useId()
  if (groups.length === 0) return null
  return (
    <section aria-labelledby={id} className="ticket-section">
      <h2 id={id} className="ticket-section__title">{title}</h2>
      {groups.map((group) => <Group key={group.eventId} name={group.eventName} when={date(group.startsAt)} tickets={group.tickets} />)}
    </section>
  )
}

/** Purchases whose money was given back, with the reason if the event was cancelled. */
function Refunds() {
  const { t, date, price } = useI18n()
  // Something extra: the tickets are seen all the same without it.
  const refunds = useQuery(orders.refunds, [])
  const id = useId()
  if (!refunds.data?.length) return null
  return (
    <section aria-labelledby={id} className="ticket-section">
      <h2 id={id} className="ticket-section__title">{t('tickets.refunded')}</h2>
      <ul className="refunds">
        {refunds.data.map((r) => (
          <li key={r.orderId} className="card">
            <p className="b">{r.eventName}</p>
            <p className="muted">{date(r.startsAt)} · {t(r.quantity === 1 ? 'seats.ticketsOne' : 'seats.tickets', { count: r.quantity })}</p>
            <p>{t('tickets.givenBack', { amount: price(r.amount) })}</p>
            {r.reason && <p className="muted">{t('tickets.cancelled', { reason: r.reason })}</p>}
          </li>
        ))}
      </ul>
    </section>
  )
}

export default function TicketsPage() {
  const { t, error } = useI18n()
  const now = useNow(60_000)
  useDocumentTitle(t('tickets.title'))
  const query = useQuery(orders.tickets, [])
  const groups = groupByEvent(query.data ?? [])
  const isPast = (group: (typeof groups)[number]) => Date.parse(group.startsAt) <= now

  return (
    <section className="page page--wide">
      <h1 className="page__title">{t('tickets.title')}</h1>
      {query.status === 'error' && <ErrorState message={error(query.error.code)} onRetry={query.reload} />}
      {!query.data && query.status === 'loading' && <Loading />}
      {query.data?.length === 0 && <EmptyTickets />}
      <Section title={t('tickets.upcoming')} groups={groups.filter((g) => !isPast(g))} />
      <Section title={t('tickets.past')} groups={groups.filter(isPast).reverse()} />
      <Refunds />
    </section>
  )
}
