import { useState } from 'react'
import { ApiError } from '../../api/client'
import { admin } from '../../api/endpoints'
import type { ReviewDetail } from '../../api/types'
import { useI18n } from '../../app/I18nProvider'
import { Button } from '../../components/Button'
import { Dialog } from '../../components/Dialog'
import { Icon } from '../../components/Icon'
import { EmptyState, ErrorState, Loading } from '../../components/StateMessage'
import { ManageShell } from '../../features/manage/ManageShell'
import { useDocumentTitle } from '../../hooks/useDocumentTitle'
import { useQuery } from '../../hooks/useQuery'

const REASON_MAX = 500

function Detail({ id, onDone, onStale }: { id: number; onDone: (message: string) => void; onStale: (message: string) => void }) {
  const { t, price, date, error: errorText } = useI18n()
  const query = useQuery((signal) => admin.event(id, signal), [id])
  const [rejecting, setRejecting] = useState(false)
  const [reason, setReason] = useState('')
  const [failure, setFailure] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)

  if (query.status === 'error') return <ErrorState message={errorText(query.error.code)} onRetry={query.reload} />
  if (!query.data) return <Loading />
  const event: ReviewDetail = query.data

  const act = async (action: () => Promise<unknown>, done: string) => {
    setBusy(true)
    setFailure(null)
    try {
      await action()
      onDone(done)
    } catch (e) {
      if (e instanceof ApiError && e.code === 'SALE_OPENING_TOO_CLOSE' && typeof e.extras.conflictingEventId === 'number') {
        const other = await admin.event(e.extras.conflictingEventId).catch(() => null)
        setFailure(t('admin.conflict', { name: other?.name ?? `#${e.extras.conflictingEventId}` }))
      } else {
        const text = errorText(e instanceof ApiError ? e.code : undefined)
        // Someone else decided first: the queue on screen is old.
        if (e instanceof ApiError && e.code === 'INVALID_STATE') onStale(text)
        else setFailure(text)
      }
    } finally {
      setBusy(false)
    }
  }

  return (
    <article className="card review" aria-labelledby="review-title">
      <h2 id="review-title" className="h2">{event.name}</h2>
      <dl className="facts">
        <div><dt>{t('admin.organizer')}</dt><dd>{event.organizerEmail}</dd></div>
        <div><dt>{t('org.venue')}</dt><dd>{event.venueName}</dd></div>
        <div><dt>{t('org.startsAt')}</dt><dd>{date(event.startsAt)}</dd></div>
        <div><dt>{t('org.opening')}</dt><dd>{date(event.saleOpensAt)}</dd></div>
        <div><dt>{t('org.closing')}</dt><dd>{date(event.saleClosesAt)}</dd></div>
        <div><dt>{t('admin.limit')}</dt><dd>{t('admin.entries', { count: event.purchaseLimit })}</dd></div>
      </dl>
      <table className="table">
        <thead><tr><th scope="col">{t('admin.zone')}</th><th scope="col">{t('admin.type')}</th><th scope="col" className="num">{t('admin.price')}</th><th scope="col" className="num">{t('org.capacity')}</th></tr></thead>
        <tbody>
          {event.zones.map((z) => (
            <tr key={z.zoneId}>
              <th scope="row">{z.zoneName}</th>
              <td>{z.type === 'SEATED' ? t('org.numbered') : t('org.general')}</td>
              <td className="num">{price(z.price)}</td>
              <td className="num">{z.capacity ?? '—'}</td>
            </tr>
          ))}
        </tbody>
      </table>
      {failure && <p className="callout callout--error" role="alert"><Icon name="alert" size={18} />{failure}</p>}
      <div className="form__actions">
        <Button variant="danger" disabled={busy} onClick={() => setRejecting(true)}>{t('admin.reject')}</Button>
        <Button disabled={busy} onClick={() => act(() => admin.approve(event.id), t('admin.approved'))}>{t('admin.approve')}</Button>
      </div>
      <Dialog
        open={rejecting}
        title={t('admin.rejectTitle')}
        onClose={() => setRejecting(false)}
        actions={
          <>
            <Button variant="secondary" onClick={() => setRejecting(false)}>{t('cancel')}</Button>
            <Button variant="danger" disabled={!reason.trim() || busy}
              onClick={() => { setRejecting(false); act(() => admin.reject(event.id, reason.trim()), t('admin.rejected')) }}>
              {t('admin.rejectConfirm')}
            </Button>
          </>
        }
      >
        <div className="field">
          <label htmlFor="reason">{t('admin.reason')}</label>
          <textarea id="reason" rows={4} maxLength={REASON_MAX} value={reason} onChange={(e) => setReason(e.target.value)} aria-describedby="reason-count" />
          <p id="reason-count" className="hint figure">{reason.length}/{REASON_MAX}</p>
        </div>
      </Dialog>
    </article>
  )
}

export default function ReviewPage() {
  const { t, error, date } = useI18n()
  useDocumentTitle(t('admin.title'))
  const queue = useQuery(admin.queue, [])
  const [selected, setSelected] = useState<number | null>(null)
  const [message, setMessage] = useState<string | null>(null)
  const [stale, setStale] = useState<string | null>(null)

  const leave = (message: string | null, stale: string | null) => {
    setMessage(message)
    setStale(stale)
    setSelected(null)
    queue.reload()
  }

  return (
    <ManageShell>
      <h1 className="page__title">{t('admin.title')}</h1>
      {message && <p className="callout callout--ok" role="status"><Icon name="check" size={18} />{message}</p>}
      {stale && <p className="callout callout--error" role="alert"><Icon name="alert" size={18} />{stale}</p>}
      {queue.status === 'error' && <ErrorState message={error(queue.error.code)} onRetry={queue.reload} />}
      {!queue.data && queue.status === 'loading' && <Loading />}
      {queue.data?.length === 0 && <EmptyState icon="review" title={t('admin.empty')} />}
      {queue.data && queue.data.length > 0 && (
        <div className="review-layout">
          <section aria-labelledby="queue-title">
            <h2 id="queue-title" className="h3">{t('admin.queue', { count: queue.data.length })}</h2>
            <ul className="queue">
              {queue.data.map((event) => (
                <li key={event.id}>
                  <button type="button" className="queue__item" aria-current={selected === event.id} onClick={() => { setSelected(event.id); setMessage(null); setStale(null) }}>
                    <span className="b">{event.name}</span>
                    <span className="muted">{event.venueName} · {date(event.startsAt)}</span>
                    <span className="muted">{event.organizerEmail}</span>
                  </button>
                </li>
              ))}
            </ul>
          </section>
          {selected === null
            ? <p className="muted review-layout__pick">{t('admin.pick')}</p>
            : <Detail key={selected} id={selected} onDone={(text) => leave(text, null)} onStale={(text) => leave(null, text)} />}
        </div>
      )}
    </ManageShell>
  )
}
