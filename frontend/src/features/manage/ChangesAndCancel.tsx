import { useId, useState } from 'react'
import { ApiError } from '../../api/client'
import { organizer } from '../../api/endpoints'
import type { Change, ManagedEvent } from '../../api/types'
import { useI18n } from '../../app/I18nProvider'
import { Button } from '../../components/Button'
import { Dialog } from '../../components/Dialog'
import { Icon } from '../../components/Icon'
import { fromVenueInput, toVenueInput } from '../../lib/venueTime'
import { sectionsLabel, standOf } from '../../lib/zones'
import { DateTimeField } from './DateTimeField'
import { LONGEST_NAME, isPrice } from './eventForm'

const REASON_MAX = 500
const TWO_DAYS = 48 * 3_600_000

const startsOf = (event: ManagedEvent) => event.functions?.map((f) => f.startsAt) ?? [event.startsAt]

/** Changes can be asked for before its first sale, never in one that opens again nor in the last two days. */
export const canAskForChanges = (event: ManagedEvent, now: number) =>
  event.status === 'APPROVED' && !event.reopened && Date.parse(event.saleOpensAt) > now
  && Date.parse(startsOf(event)[0]) - now >= TWO_DAYS && event.change?.status !== 'PENDING'

export const canCancel = (event: ManagedEvent, now: number) => event.status === 'APPROVED' && Date.parse(startsOf(event)[0]) > now

/** What would change, before and after. */
export function ChangeTable({ event, change }: { event: Pick<ManagedEvent, 'name' | 'startsAt' | 'functions' | 'zones'>; change: Change }) {
  const { t, date, price } = useI18n()
  const starts = event.functions?.map((f) => f.startsAt) ?? [event.startsAt]
  const rows: [string, string, string][] = []
  if (change.name !== event.name) rows.push([t('org.name'), event.name, change.name])
  change.starts.forEach((start, i) => {
    if (starts[i] && Date.parse(start) !== Date.parse(starts[i])) rows.push([starts.length > 1 ? t('org.dateNumber', { number: i + 1 }) : t('org.date'), date(starts[i]), date(start)])
  })
  const alike = new Map<string, { names: string[]; before: string; after: string }>()
  for (const zone of event.zones) {
    const next = change.prices[zone.zoneId]
    if (next === undefined || Number(next) === Number(zone.price)) continue
    // The sections of a stand that change alike are one line.
    const line = `${standOf(zone.zoneName)}|${zone.price}|${next}`
    const row = alike.get(line) ?? { names: [], before: price(zone.price), after: price(next) }
    row.names.push(zone.zoneName)
    alike.set(line, row)
  }
  for (const { names, before, after } of alike.values()) rows.push([sectionsLabel(names), before, after])
  if (rows.length === 0) return <p className="muted">{t('org.nothingLeft')}</p>
  return (
    <table className="table table--cards">
      <thead><tr><th scope="col">{t('org.what')}</th><th scope="col">{t('org.before')}</th><th scope="col">{t('org.after')}</th></tr></thead>
      <tbody>{rows.map(([what, before, after]) => <tr key={what + after}><th scope="row">{what}</th><td data-label={t('org.before')}>{before}</td><td className="b" data-label={t('org.after')}>{after}</td></tr>)}</tbody>
    </table>
  )
}

/** The answer to the last request, or the one still waiting. */
export function LastChange({ event, busy, onWithdraw }: { event: ManagedEvent; busy: boolean; onWithdraw: () => void }) {
  const { t } = useI18n()
  const change = event.change
  if (!change || change.status === 'WITHDRAWN') return null
  if (change.status === 'ACCEPTED') return <p className="callout callout--ok"><Icon name="check" size={18} />{t('org.changeAccepted')}</p>
  if (change.status === 'REJECTED') return <p className="callout callout--error"><Icon name="info" size={18} />{t('org.changeRejected', { reason: change.answer ?? '' })}</p>
  return (
    <section className="card form" aria-label={t('org.changePending')}>
      <h2 className="h3">{t('org.changePending')}</h2>
      <p className="hint">{t('org.changePendingHint')}</p>
      <ChangeTable event={event} change={change} />
      <p>{t('org.reason', { reason: change.reason })}</p>
      <div className="form__actions"><Button variant="secondary" disabled={busy} onClick={onWithdraw}>{t('org.changeWithdraw')}</Button></div>
    </section>
  )
}

export function ChangeForm({ event, onSent, onClose }: { event: ManagedEvent; onSent: (event: ManagedEvent) => void; onClose: () => void }) {
  const { t, error: errorText } = useI18n()
  const id = useId()
  const original = startsOf(event)
  const [name, setName] = useState(event.name)
  const [starts, setStarts] = useState(() => original.map(toVenueInput))
  const [prices, setPrices] = useState<Record<number, string>>(() => Object.fromEntries(event.zones.map((z) => [z.zoneId, String(Number(z.price))])))
  const [reason, setReason] = useState('')
  const [problem, setProblem] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)
  const stands = [...new Set(event.zones.map((z) => standOf(z.zoneName)))].map((stand) => ({ stand, zones: event.zones.filter((z) => standOf(z.zoneName) === stand) }))

  const send = async () => {
    const wrong = !name.trim() || starts.some((s) => !s) ? 'org.fillAll'
      : Object.values(prices).some((p) => !isPrice(p)) ? 'org.priceFormat'
        : !reason.trim() ? 'org.changeReasonNeeded' : null
    if (wrong) return setProblem(t(wrong))
    setBusy(true)
    setProblem(null)
    try {
      onSent(await organizer.askForChanges(event.id, {
        name: name.trim(),
        starts: starts.map((s, i) => (toVenueInput(original[i]) === s ? original[i] : fromVenueInput(s))),
        prices: event.zones.map((z) => ({ zoneId: z.zoneId, price: Number(prices[z.zoneId]).toFixed(2) })),
        reason: reason.trim(),
      }))
    } catch (e) {
      setProblem(errorText(e instanceof ApiError ? e.code : undefined))
      setBusy(false)
    }
  }

  return (
    <form className="card form" aria-labelledby={`${id}-title`} noValidate onSubmit={(e) => { e.preventDefault(); void send() }}>
      <h2 id={`${id}-title`} className="h3">{t('org.askChanges')}</h2>
      <p className="hint">{t('org.changeHint')}</p>
      <div className="field">
        <label htmlFor={`${id}-name`}>{t('org.name')}</label>
        <input id={`${id}-name`} maxLength={LONGEST_NAME} value={name} onChange={(e) => setName(e.target.value)} />
      </div>
      {starts.map((start, i) => (
        <DateTimeField key={i} id={`${id}-start-${i}`} label={starts.length > 1 ? t('org.dateNumber', { number: i + 1 }) : t('org.startsAt')} value={start}
          onChange={(value) => setStarts((all) => all.map((s, j) => (j === i ? value : s)))} except={event.id}
          taking={{ what: 'venue', venueId: event.venueId, minutes: event.durationMinutes ?? 120 }} />
      ))}
      <div className="form__row">
        {stands.map(({ stand, zones }) => {
          const own = new Set(zones.map((z) => prices[z.zoneId]))
          return (
            <div key={stand} className="field">
              <label htmlFor={`${id}-${stand}`}>{t('org.priceOf', { zone: stand })}</label>
              <input id={`${id}-${stand}`} inputMode="decimal" className="input--short" value={own.size === 1 ? [...own][0] : ''}
                placeholder={own.size === 1 ? undefined : t('org.severalPrices')}
                onChange={(e) => setPrices((all) => ({ ...all, ...Object.fromEntries(zones.map((z) => [z.zoneId, e.target.value.replace(',', '.')])) }))} />
            </div>
          )
        })}
      </div>
      <div className="field">
        <label htmlFor={`${id}-reason`}>{t('org.changeReason')}</label>
        <textarea id={`${id}-reason`} rows={3} maxLength={REASON_MAX} value={reason} onChange={(e) => setReason(e.target.value)} />
      </div>
      {problem && <p className="form-error" role="alert"><Icon name="alert" size={18} />{problem}</p>}
      <div className="form__actions">
        <Button type="submit" disabled={busy}>{t('org.changeSend')}</Button>
        <Button variant="secondary" onClick={onClose}>{t('close')}</Button>
      </div>
    </form>
  )
}

export function CancelDialog({ event, open, onClose, onConfirm }: { event: ManagedEvent; open: boolean; onClose: () => void; onConfirm: (reason: string) => void }) {
  const { t, price } = useI18n()
  const id = useId()
  const [reason, setReason] = useState('')
  return (
    <Dialog open={open} title={t('org.cancelTitle', { name: event.name })} onClose={onClose}
      actions={
        <>
          <Button variant="secondary" autoFocus onClick={onClose}>{t('org.cancelKeep')}</Button>
          <Button variant="danger" disabled={!reason.trim()} onClick={() => onConfirm(reason.trim())}>{t(event.sales.sold > 0 ? 'org.cancelRefund' : 'org.cancelEvent')}</Button>
        </>
      }
    >
      <p>{event.sales.sold > 0 ? t('org.cancelText', { count: event.sales.sold, amount: price(event.sales.revenue) }) : t('org.cancelTextEmpty')}</p>
      <div className="field">
        <label htmlFor={id}>{t('org.cancelReason')}</label>
        <textarea id={id} rows={3} maxLength={REASON_MAX} value={reason} onChange={(e) => setReason(e.target.value)} />
      </div>
    </Dialog>
  )
}
