import { useState } from 'react'
import { Link, useSearchParams } from 'react-router'
import { ApiError } from '../../api/client'
import { admin } from '../../api/endpoints'
import type { AdminSummary, EventStatus, ReviewDetail, SaleGlance } from '../../api/types'
import { useI18n } from '../../app/I18nProvider'
import { Button } from '../../components/Button'
import { Dialog } from '../../components/Dialog'
import { Icon } from '../../components/Icon'
import { EmptyState, ErrorState, Loading } from '../../components/StateMessage'
import { ChangeTable } from '../../features/manage/ChangesAndCancel'
import { ManageShell, StatusTag } from '../../features/manage/ManageShell'
import { useDocumentTitle } from '../../hooks/useDocumentTitle'
import { useQuery } from '../../hooks/useQuery'
import type { MessageKey } from '../../i18n/messages'
import { durationText } from '../../lib/format'
import { sectionsLabel, standOf } from '../../lib/zones'

const REASON_MAX = 500

/** The sections of a stand that cost the same are one line. */
function priceLines(zones: ReviewDetail['zones']) {
  const lines = new Map<string, (typeof zones)[number] & { names: string[] }>()
  for (const zone of zones) {
    const key = `${standOf(zone.zoneName)}|${zone.price}`
    const line = lines.get(key)
    if (line) line.names.push(zone.zoneName)
    else lines.set(key, { ...zone, names: [zone.zoneName] })
  }
  return [...lines.values()]
}

type View = EventStatus | 'CHANGES'
const VIEWS: View[] = ['IN_REVIEW', 'CHANGES', 'APPROVED', 'REJECTED', 'CANCELLED']

/** What is waiting, what is on sale and how today goes. The queue below does not depend on it. */
function Today() {
  const { t, price, date } = useI18n()
  const query = useQuery<AdminSummary>(admin.summary, [])
  if (!query.data) return null
  const { inReview, outOfTime, changes, saleNow, nextSale, soldToday, revenueToday } = query.data
  const sale = (label: string, one: SaleGlance | null, open: boolean) => (
    <div className="summary__sale">
      <dt>{label}</dt>
      <dd>{one ? <><span className="b">{one.name}</span> <span className="muted nums">{open ? t('org.soldOf', { sold: one.sold, capacity: one.capacity }) : date(one.opensAt)}</span></> : t('admin.noSale')}</dd>
    </div>
  )
  return (
    <section className="card summary" aria-label={t('admin.today')}>
      <dl className="summary__list">
        <div className="summary__main"><dt>{t('org.soldTickets')}</dt><dd className="figure">{soldToday}</dd></div>
        <div className="summary__main"><dt>{t('org.revenue')}</dt><dd className="figure">{price(revenueToday)}</dd></div>
        <div className="summary__main"><dt>{t('admin.waiting')}</dt><dd className="figure">{inReview}</dd></div>
        <div className="summary__main"><dt>{t('admin.waitingChanges')}</dt><dd className="figure">{changes}</dd></div>
        {sale(t('admin.saleNow'), saleNow, true)}
        {sale(t('admin.nextSale'), nextSale, false)}
      </dl>
      {outOfTime > 0 && <p className="callout callout--error callout--inline"><Icon name="clock" size={18} />{t(outOfTime === 1 ? 'admin.outOfTimeOne' : 'admin.outOfTime', { count: outOfTime })}</p>}
    </section>
  )
}

function History({ entries }: { entries: NonNullable<ReviewDetail['history']> }) {
  const { t, date } = useI18n()
  if (entries.length === 0) return null
  return (
    <section>
      <h3 className="h3">{t('admin.history')}</h3>
      <ol className="history" aria-label={t('admin.history')}>
        {entries.map((entry, i) => (
          <li key={i}>
            <span className="b">{t(`history.${entry.action}` as MessageKey)}</span> <span className="muted">{date(entry.at)} · {entry.by}</span>
            {entry.reason && <p>{entry.reason}</p>}
          </li>
        ))}
      </ol>
    </section>
  )
}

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
  const inReview = event.status === 'IN_REVIEW'
  const change = event.change?.status === 'PENDING' ? event.change : null
  const functions = event.functions ?? []

  const act = async (action: () => Promise<unknown>, done: string) => {
    setBusy(true)
    setFailure(null)
    try {
      await action()
      onDone(done)
    } catch (e) {
      if (e instanceof ApiError && (e.code === 'SALE_OPENING_TOO_CLOSE' || e.code === 'VENUE_BUSY') && typeof e.extras.conflictingEventId === 'number') {
        const other = await admin.event(e.extras.conflictingEventId).catch(() => null)
        setFailure(t(e.code === 'VENUE_BUSY' ? 'admin.venueConflict' : 'admin.conflict', { name: other?.name ?? `#${e.extras.conflictingEventId}` }))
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
      <header className="manage__header">
        <h2 id="review-title" className="h2">{event.name}</h2>
        {!inReview && <StatusTag status={event.status} />}
      </header>
      {change && (
        <section className="callout callout--info callout--block" aria-label={t('org.changePending')}>
          <p>{t('org.reason', { reason: change.reason })}</p>
          <ChangeTable event={event} change={change} />
        </section>
      )}
      <dl className="facts">
        <div><dt>{t('admin.organizer')}</dt><dd>{event.organizerEmail}</dd></div>
        <div><dt>{t('org.venue')}</dt><dd>{event.venueName}</dd></div>
        <div><dt>{t(functions.length > 1 ? 'org.dates' : 'org.startsAt')}</dt><dd>{functions.length > 1 ? functions.map((f) => <span key={f.id} className="facts__line">{date(f.startsAt)}</span>) : date(event.startsAt)}</dd></div>
        {event.durationMinutes && <div><dt>{t('org.duration')}</dt><dd>{durationText(event.durationMinutes)}</dd></div>}
        {event.category && <div><dt>{t('org.category')}</dt><dd>{t(`category.${event.category}`)}</dd></div>}
        <div><dt>{t('org.opening')}</dt><dd>{date(event.saleOpensAt)}</dd></div>
        <div><dt>{t('org.closing')}</dt><dd>{date(event.saleClosesAt)}</dd></div>
        <div><dt>{t('admin.limit')}</dt><dd>{t('admin.entries', { count: event.purchaseLimit })}</dd></div>
      </dl>
      <table className="table table--cards">
        <thead><tr><th scope="col">{t('admin.zone')}</th><th scope="col">{t('admin.type')}</th><th scope="col" className="num">{t('admin.price')}</th><th scope="col" className="num">{t('org.capacity')}</th></tr></thead>
        <tbody>
          {priceLines(event.zones).map((z) => (
            <tr key={z.names[0]}>
              <th scope="row">{sectionsLabel(z.names)}</th>
              <td data-label={t('admin.type')}>{z.type === 'SEATED' ? t('org.numbered') : t('org.general')}</td>
              <td className="num" data-label={t('admin.price')}>{price(z.price)}</td>
              <td className="num" data-label={t('org.capacity')}>{z.capacity ?? '—'}</td>
            </tr>
          ))}
        </tbody>
      </table>
      {failure && <p className="callout callout--error" role="alert"><Icon name="alert" size={18} />{failure}</p>}
      <History entries={event.history ?? []} />
      <p><Link to={`/admin/eventos/${event.id}/vista`}>{t('admin.preview')}</Link></p>
      {(inReview || change) && <div className="form__actions">
        <Button variant="danger" disabled={busy} onClick={() => setRejecting(true)}>{t('admin.reject')}</Button>
        <Button disabled={busy} onClick={() => (change ? act(() => admin.acceptChanges(event.id), t('admin.changesAccepted')) : act(() => admin.approve(event.id), t('admin.approved')))}>
          {t(change ? 'admin.acceptChanges' : 'admin.approve')}
        </Button>
      </div>}
      <Dialog
        open={rejecting}
        title={t(change ? 'admin.rejectChangesTitle' : 'admin.rejectTitle')}
        onClose={() => setRejecting(false)}
        actions={
          <>
            <Button variant="secondary" onClick={() => setRejecting(false)}>{t('cancel')}</Button>
            <Button variant="danger" disabled={!reason.trim() || busy}
              onClick={() => { setRejecting(false); act(() => (change ? admin.rejectChanges(event.id, reason.trim()) : admin.reject(event.id, reason.trim())), t(change ? 'admin.changesRejected' : 'admin.rejected')) }}>
              {t(change ? 'admin.rejectChanges' : 'admin.rejectConfirm')}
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
  const [params, setParams] = useSearchParams()
  const view = VIEWS.find((v) => v === params.get('estado')) ?? 'IN_REVIEW'
  // The list of the status seen before is not the one of this status.
  const listed = useQuery(async (signal) => ({ view, events: await (view === 'CHANGES' ? admin.changes(signal) : admin.events(view, signal)) }), [view])
  const queue = { ...listed, data: listed.data?.view === view ? listed.data.events : undefined }
  const [selected, setSelected] = useState<number | null>(null)
  const [message, setMessage] = useState<string | null>(null)
  const [round, setRound] = useState(0)
  const [stale, setStale] = useState<string | null>(null)

  const leave = (message: string | null, stale: string | null) => {
    setMessage(message)
    setStale(stale)
    setSelected(null)
    setRound((r) => r + 1)
    queue.reload()
  }

  return (
    <ManageShell>
      <h1 className="page__title">{t('admin.title')}</h1>
      <Today key={round} />
      <fieldset className="segmented segmented--small segmented--wrap">
        <legend className="visually-hidden">{t('org.status')}</legend>
        {VIEWS.map((v) => (
          <label key={v}>
            <input type="radio" name="estado" checked={view === v} onChange={() => { setSelected(null); setMessage(null); setStale(null); setParams(v === 'IN_REVIEW' ? {} : { estado: v }, { replace: true }) }} />
            <span>{v === 'CHANGES' ? t('admin.changesTab') : t(`status.${v}`)}</span>
          </label>
        ))}
      </fieldset>
      {message && <p className="callout callout--ok" role="status"><Icon name="check" size={18} />{message}</p>}
      {stale && <p className="callout callout--error" role="alert"><Icon name="alert" size={18} />{stale}</p>}
      {queue.status === 'error' && <ErrorState message={error(queue.error.code)} onRetry={queue.reload} />}
      {!queue.data && queue.status === 'loading' && <Loading />}
      {queue.data?.length === 0 && <EmptyState icon="review" title={t(view === 'IN_REVIEW' ? 'admin.empty' : 'admin.emptyStatus')} />}
      {queue.data && queue.data.length > 0 && (
        <div className="review-layout">
          <section aria-labelledby="queue-title">
            <h2 id="queue-title" className="h3">{view === 'IN_REVIEW' ? t('admin.queue', { count: queue.data.length }) : t(queue.data.length === 1 ? 'admin.countOne' : 'admin.count', { count: queue.data.length })}</h2>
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
