import { useState } from 'react'
import { ApiError } from '../../api/client'
import { organizer } from '../../api/endpoints'
import type { ManagedEvent, Venue } from '../../api/types'
import { useI18n } from '../../app/I18nProvider'
import { Button } from '../../components/Button'
import { Icon } from '../../components/Icon'
import { useNow } from '../../hooks/useNow'
import { durationText } from '../../lib/format'
import { zoneGroups } from '../../lib/zones'
import { CancelDialog, ChangeForm, LastChange, canAskForChanges, canCancel } from './ChangesAndCancel'
import { StatusTag } from './ManageShell'
import { SalesByZone } from './OrganizerPlans'
import { ReopenSale, canReopen } from './ReopenSale'

/** An event that is in review or approved: a page to read, with what its state allows. */
export function EventSummary({ event, venue, onChange, said }: { event: ManagedEvent; venue?: Venue; onChange: (event: ManagedEvent, message: string) => void; said?: string | null }) {
  const { t, date, price, error: errorText } = useI18n()
  const now = useNow(60_000)
  const [busy, setBusy] = useState(false)
  const [failure, setFailure] = useState<string | null>(null)
  const [asking, setAsking] = useState(false)
  const [cancelling, setCancelling] = useState(false)
  const inReview = event.status === 'IN_REVIEW'
  const cancelled = event.status === 'CANCELLED'
  const functions = event.functions ?? []
  const groups = zoneGroups(event.zones.map((z) => ({ id: z.zoneId, name: z.zoneName, type: z.type, price: z.price })),
    event.zones.map((z) => ({ capacity: z.capacity ?? 0, available: 0 })))

  const run = async (action: () => Promise<ManagedEvent>, message: string) => {
    setBusy(true)
    setFailure(null)
    try {
      onChange(await action(), message)
    } catch (e) {
      setFailure(errorText(e instanceof ApiError ? e.code : undefined))
    } finally {
      setBusy(false)
    }
  }

  return (
    <div className="org-form">
      <header className="manage__header">
        <h1 className="page__title">{event.name}</h1>
        <StatusTag status={event.status} />
      </header>
      {said && <p className="callout callout--ok" role="status"><Icon name="check" size={18} />{said}</p>}
      {cancelled
        ? <p className="callout callout--error"><Icon name="info" size={18} />{t('org.reason', { reason: event.cancellationReason ?? '' })}</p>
        : <p className="callout callout--info"><Icon name="lock" size={18} />{t(inReview ? 'org.lockedReview' : 'org.lockedApproved')}</p>}
      {failure && <p className="form-error" role="alert"><Icon name="alert" size={18} />{failure}</p>}
      {canReopen(event, now) && <ReopenSale event={event} onReopened={(reopened) => onChange(reopened, t('org.reopened'))} />}
      <LastChange event={event} busy={busy} onWithdraw={() => run(() => organizer.withdrawChanges(event.id), t('org.changeWithdrawn'))} />
      {asking && canAskForChanges(event, now) && (
        <ChangeForm event={event} onClose={() => setAsking(false)} onSent={(next) => { setAsking(false); onChange(next, t('org.changeSent')) }} />
      )}
      <section className="card" aria-label={t('org.data')}>
        <dl className="facts">
          <div><dt>{t('org.venue')}</dt><dd>{event.venueName}</dd></div>
          <div><dt>{t('org.category')}</dt><dd>{t(`category.${event.category ?? 'OTHER'}`)}</dd></div>
          <div><dt>{t('org.startsAt')}</dt><dd>{date(event.startsAt)}</dd></div>
          {event.durationMinutes && <div><dt>{t('org.duration')}</dt><dd>{durationText(event.durationMinutes)}</dd></div>}
          <div><dt>{t('org.opening')}</dt><dd>{date(event.saleOpensAt)}</dd></div>
          <div><dt>{t('org.closing')}</dt><dd>{date(event.saleClosesAt)}</dd></div>
          <div><dt>{t('org.limit')}</dt><dd>{t('admin.entries', { count: event.purchaseLimit })}</dd></div>
          {!inReview && <div><dt>{t('org.soldTickets')}</dt><dd>{t('org.soldOf', { sold: event.sales.sold, capacity: event.sales.capacity })}</dd></div>}
          {!inReview && <div><dt>{t('org.revenue')}</dt><dd>{price(event.sales.revenue)}</dd></div>}
        </dl>
        <table className="table table--cards">
          <thead><tr><th scope="col">{t('org.zone')}</th><th scope="col">{t('admin.type')}</th><th scope="col" className="num">{t('admin.price')}</th><th scope="col" className="num">{t('org.capacity')}</th></tr></thead>
          <tbody>
            {groups.map((g) => (
              <tr key={g.name}>
                <th scope="row">{g.name}</th>
                <td data-label={t('admin.type')}>{g.type === 'SEATED' ? t('org.numbered') : t('org.general')}</td>
                <td className="num" data-label={t('admin.price')}>{g.min === g.max ? price(g.min) : `${price(g.min)} – ${price(g.max)}`}</td>
                <td className="num" data-label={t('org.capacity')}>{g.type === 'GENERAL' ? g.capacity : '—'}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </section>
      {functions.length > 1 && (
        <section className="card">
          <table className="table table--cards" aria-label={t('org.dates')}>
            <thead><tr><th scope="col">{t('org.date')}</th><th scope="col" className="num">{t('org.soldTickets')}</th></tr></thead>
            <tbody>
              {functions.map((f) => (
                <tr key={f.id}><th scope="row">{date(f.startsAt)}</th><td className="num" data-label={t('org.soldTickets')}>{t('org.soldOf', { sold: f.sold, capacity: f.capacity })}</td></tr>
              ))}
            </tbody>
          </table>
        </section>
      )}
      {event.status === 'APPROVED' && <SalesByZone event={event} venue={venue} />}
      {canCancel(event, now) && (
        <div className="form__actions">
          {canAskForChanges(event, now) && !asking && <Button variant="secondary" onClick={() => setAsking(true)}>{t('org.askChanges')}</Button>}
          <Button variant="danger" disabled={busy} onClick={() => setCancelling(true)}>{t('org.cancelEvent')}</Button>
        </div>
      )}
      {cancelling && <CancelDialog event={event} open onClose={() => setCancelling(false)}
        onConfirm={(reason) => { setCancelling(false); void run(() => organizer.cancel(event.id, reason), t('org.cancelled')) }} />}
      {inReview && (
        <div className="form__actions">
          <Button variant="secondary" disabled={busy} onClick={() => run(() => organizer.withdraw(event.id), t('org.withdrawn'))}>{t('org.withdraw')}</Button>
        </div>
      )}
    </div>
  )
}
