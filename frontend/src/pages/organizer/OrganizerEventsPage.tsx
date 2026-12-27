import { Fragment } from 'react'
import { Link } from 'react-router'
import { organizer } from '../../api/endpoints'
import { useI18n } from '../../app/I18nProvider'
import { ButtonLink } from '../../components/Button'
import { Icon } from '../../components/Icon'
import { EmptyState, ErrorState, Loading } from '../../components/StateMessage'
import { ManageShell, StatusTag } from '../../features/manage/ManageShell'
import { useDocumentTitle } from '../../hooks/useDocumentTitle'
import { useQuery } from '../../hooks/useQuery'
import { formatShortDate } from '../../lib/format'

export default function OrganizerEventsPage() {
  const { t, lang, error } = useI18n()
  useDocumentTitle(t('org.title'))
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
        <div className="table-wrap card">
          <table className="table">
            <thead>
              <tr>
                <th scope="col">{t('org.name')}</th>
                <th scope="col">{t('org.venue')}</th>
                <th scope="col">{t('org.date')}</th>
                <th scope="col">{t('org.opening')}</th>
                <th scope="col">{t('org.status')}</th>
              </tr>
            </thead>
            <tbody>
              {query.data.map((event) => (
                <Fragment key={event.id}>
                  <tr>
                    <th scope="row"><Link to={`/organizador/eventos/${event.id}`}>{event.name}</Link></th>
                    <td>{event.venueName}</td>
                    <td>{formatShortDate(event.startsAt, lang)}</td>
                    <td>{formatShortDate(event.saleOpensAt, lang)}</td>
                    <td><StatusTag status={event.status} /></td>
                  </tr>
                  {event.status === 'REJECTED' && event.rejectionReason && (
                    <tr className="table__detail">
                      <td colSpan={5}>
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
