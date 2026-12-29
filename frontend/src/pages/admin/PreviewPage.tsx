import { useParams } from 'react-router'
import { admin } from '../../api/endpoints'
import { useI18n } from '../../app/I18nProvider'
import { BackLink } from '../../components/BackLink'
import { Icon } from '../../components/Icon'
import { ErrorState, Loading } from '../../components/StateMessage'
import { useDocumentTitle } from '../../hooks/useDocumentTitle'
import { useNow } from '../../hooks/useNow'
import { useQuery } from '../../hooks/useQuery'
import { opensIn } from '../../lib/countdown'
import { EventSheet } from '../EventPage'

/** Any event as buyers will see it, although it is not published. Nothing can be bought from here. */
export default function PreviewPage() {
  const { eventId = '' } = useParams()
  const { t, error } = useI18n()
  const now = useNow()
  const query = useQuery((signal) => admin.preview(eventId, signal), [eventId])
  useDocumentTitle(t('admin.preview'))

  if (query.status === 'error') return <ErrorState message={error(query.error.code)} onRetry={query.reload} />
  if (!query.data) return <Loading />
  const event = { ...query.data, functions: undefined }
  const sale = Date.parse(event.saleClosesAt) <= now ? 'closed' : opensIn(event.saleOpensAt, now).open ? 'open' : 'notYet'
  return (
    <article className="event">
      <BackLink to="/admin" />
      <p className="callout callout--info"><Icon name="info" size={18} />{t('admin.previewNote')}</p>
      <EventSheet event={event} availability={event.zones.map(() => ({ available: 1, capacity: 1 }))} sale={sale} now={now} />
    </article>
  )
}
