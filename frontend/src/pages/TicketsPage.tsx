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
      <ButtonLink to="/">{t('tickets.browse')}</ButtonLink>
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
        </div>
      </TicketShape>
    </li>
  )
}

function Group({ name, when, tickets }: { name: string; when: string; tickets: Ticket[] }) {
  const id = useId()
  return (
    <section aria-labelledby={id} className="ticket-group">
      <h2 id={id} className="ticket-group__title"><span>{name}</span> <span className="muted">{when}</span></h2>
      <ul className="purchase-list">
        {groupByOrder(tickets).map((order) => <Purchase key={order.orderId} tickets={order.tickets} />)}
      </ul>
    </section>
  )
}

export default function TicketsPage() {
  const { t, date, error } = useI18n()
  useDocumentTitle(t('tickets.title'))
  const query = useQuery(orders.tickets, [])

  return (
    <section className="page page--wide">
      <h1 className="page__title">{t('tickets.title')}</h1>
      {query.status === 'error' && <ErrorState message={error(query.error.code)} onRetry={query.reload} />}
      {!query.data && query.status === 'loading' && <Loading />}
      {query.data?.length === 0 && <EmptyTickets />}
      {query.data && query.data.length > 0 && groupByEvent(query.data).map((group) => (
        <Group key={group.eventId} name={group.eventName} when={date(group.startsAt)} tickets={group.tickets} />
      ))}
    </section>
  )
}
