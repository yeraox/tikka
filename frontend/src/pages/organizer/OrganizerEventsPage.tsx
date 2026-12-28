import { Fragment } from 'react'
import { Link } from 'react-router'
import { organizer } from '../../api/endpoints'
import { useI18n } from '../../app/I18nProvider'
import { ButtonLink } from '../../components/Button'
import { Icon } from '../../components/Icon'
import { EmptyState, ErrorState, Loading } from '../../components/StateMessage'
import { canReopen } from '../../features/manage/ReopenSale'
import { ManageShell, StatusTag } from '../../features/manage/ManageShell'
import { useDocumentTitle } from '../../hooks/useDocumentTitle'
import { useNow } from '../../hooks/useNow'
import { useQuery } from '../../hooks/useQuery'
import type { EventStatus, ManagedEvent } from '../../api/types'
import { formatShortDate } from '../../lib/format'

const STATUSES: EventStatus[] = ['DRAFT', 'IN_REVIEW', 'APPROVED', 'REJECTED']

/** How the events are going, at a glance: tickets sold, what they brought in and how many events in each state. */
function Summary({ events }: { events: ManagedEvent[] }) {
  const { t, price } = useI18n()
  const sold = events.reduce((sum, e) => sum + e.sales.sold, 0)
  const revenue = events.reduce((cents, e) => cents + Math.round(Number(e.sales.revenue) * 100), 0) / 100
  return (
    <section className="card summary" aria-label={t('org.summary')}>
      <dl className="summary__list">
        <div className="summary__main"><dt>{t('org.soldTickets')}</dt><dd className="figure">{sold}</dd></div>
        <div className="summary__main"><dt>{t('org.revenue')}</dt><dd className="figure">{price(revenue)}</dd></div>
        {STATUSES.map((status) => {
          const count = events.filter((e) => e.status === status).length
          return count > 0 && <div key={status}><dt>{t(`status.${status}`)}</dt><dd className="figure">{count}</dd></div>
        })}
      </dl>
    </section>
  )
}

export default function OrganizerEventsPage() {
  const { t, lang, error, price } = useI18n()
  useDocumentTitle(t('org.title'))
  const now = useNow(60_000)
  const query = useQuery(organizer.events, [])

  return (
    <ManageShell>
      <header className="manage__header">
        <h1 className="page__title">{t('org.title')}</h1>
        <ButtonLink to="/organizador/eventos/nuevo" size="sm"><Icon name="plus" size={18} />{t('org.create')}</ButtonLink>
      </header>
      {query.status === 'error' && <ErrorState message={error(query.error.code)} onRetry={query.reload} />}
      {!query.data && query.status === 'loading' && <Loading />}
      {query.data?.length === 0 && <EmptyState icon="grid" title={t('org.empty')} />}
      {query.data && query.data.length > 0 && (
        <Summary events={query.data} />
      )}
      {query.data && query.data.length > 0 && (
        <div className="table-wrap card">
          <table className="table table--cards">
            <thead>
              <tr>
                <th scope="col">{t('org.name')}</th>
                <th scope="col">{t('org.venue')}</th>
                <th scope="col">{t('org.date')}</th>
                <th scope="col">{t('org.opening')}</th>
                <th scope="col">{t('org.sales')}</th>
                <th scope="col">{t('org.status')}</th>
              </tr>
            </thead>
            <tbody>
              {query.data.map((event) => (
                <Fragment key={event.id}>
                  <tr>
                    <th scope="row"><Link to={`/organizador/eventos/${event.id}`}>{event.name}</Link></th>
                    <td data-label={t('org.venue')}>{event.venueName}</td>
                    <td data-label={t('org.date')}>{formatShortDate(event.startsAt, lang)}</td>
                    <td data-label={t('org.opening')}>{formatShortDate(event.saleOpensAt, lang)}</td>
                    <td data-label={t('org.sales')}>
                      <span className="nums">{t('org.soldOf', { sold: event.sales.sold, capacity: event.sales.capacity })} · {price(event.sales.revenue)}</span>
                    </td>
                    <td data-label={t('org.status')}>
                      <span className="sale-status">
                        <StatusTag status={event.status} />
                        {canReopen(event, now) && (
                          <Link to={`/organizador/eventos/${event.id}`} aria-label={`${t('org.reopenTitle')}: ${event.name}`}>{t('org.reopenTitle')}</Link>
                        )}
                      </span>
                    </td>
                  </tr>
                  {event.status === 'REJECTED' && event.rejectionReason && (
                    <tr className="table__detail">
                      <td colSpan={6}>
                        <p className="callout callout--error callout--inline"><Icon name="info" size={18} />{t('org.reason', { reason: event.rejectionReason })}</p>
                      </td>
                    </tr>
                  )}
                </Fragment>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </ManageShell>
  )
}
