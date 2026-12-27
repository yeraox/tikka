import { useParams } from 'react-router'
import { orders } from '../api/endpoints'
import { BackLink } from '../components/BackLink'
import { useI18n } from '../app/I18nProvider'
import { Icon } from '../components/Icon'
import { QrCode } from '../components/QrCode'
import { ErrorState, Loading } from '../components/StateMessage'
import { TicketShape } from '../components/TicketShape'
import { ticketPlace } from '../features/tickets/ticketText'
import { useDocumentTitle } from '../hooks/useDocumentTitle'
import { useQuery } from '../hooks/useQuery'

export default function TicketDetailPage() {
  const { code = '' } = useParams()
  const { t, date, error } = useI18n()
  useDocumentTitle(t('ticket.title'))
  const query = useQuery(orders.tickets, [])

  if (query.status === 'error') return <ErrorState message={error(query.error.code)} onRetry={query.reload} />
  if (!query.data) return <Loading />
  const ticket = query.data.find((tk) => tk.code === code)
  if (!ticket) return <ErrorState message={t('tickets.notFound')} />

  return (
    <section className="page page--narrow ticket-detail">
      <BackLink to="/entradas" />
      <h1 className="visually-hidden">{t('ticket.title')}</h1>
      <TicketShape orientation="horizontal" at={150} className="ticket-detail__card">
        <span className="ticket-detail__top">
          <span className="ticket-detail__event">{ticket.eventName}</span>
          <span className="muted">{date(ticket.startsAt)}</span>
          <span className="b">{ticketPlace(ticket, t)}</span>
        </span>
        <span className="ticket-detail__bottom">
          <span className="code code--large">{ticket.code}</span>
          <QrCode value={ticket.code} label={`${t('tickets.code')} ${ticket.code}`} />
        </span>
      </TicketShape>
      <p className="ticket-detail__note"><Icon name="ticket" size={18} />{t('tickets.show')}</p>
    </section>
  )
}
