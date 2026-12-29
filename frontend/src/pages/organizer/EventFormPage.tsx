import { useRef, useState, type ReactNode } from 'react'
import { useLocation, useNavigate, useParams } from 'react-router'
import { ApiError } from '../../api/client'
import { organizer } from '../../api/endpoints'
import { CATEGORIES, type ManagedEvent, type Venue } from '../../api/types'
import { useI18n } from '../../app/I18nProvider'
import { BackLink } from '../../components/BackLink'
import { Button } from '../../components/Button'
import { Dialog } from '../../components/Dialog'
import { Icon } from '../../components/Icon'
import { ErrorState, Loading } from '../../components/StateMessage'
import { draftOf, emptyDraft, requestOf, validate, type DraftErrors, type EventDraft } from '../../features/manage/eventForm'
import { ReopenSale, canReopen } from '../../features/manage/ReopenSale'
import { ManageShell, StatusTag } from '../../features/manage/ManageShell'
import { useDocumentTitle } from '../../hooks/useDocumentTitle'
import { useUnsavedChanges } from '../../hooks/useUnsavedChanges'
import { useQuery } from '../../hooks/useQuery'
import type { MessageKey } from '../../i18n/messages'
import { standOf } from '../../lib/zones'

function Field({ id, label, error, children }: { id: string; label: string; error?: string; children: ReactNode }) {
  return (
    <div className="field">
      <label htmlFor={id}>{label}</label>
      {children}
      {error && <p id={`${id}-error`} className="field__error"><Icon name="alert" size={16} />{error}</p>}
    </div>
  )
}

/** The zones of a venue by stand: "Grada Baja 101", "Grada Baja 102"... are sections of the same one. */
function standsOf(venue: Venue): { name: string; zones: Venue['zones'] }[] {
  const stands = new Map<string, Venue['zones']>()
  for (const zone of venue.zones) {
    const name = standOf(zone.name)
    stands.set(name, [...(stands.get(name) ?? []), zone])
  }
  return [...stands].map(([name, zones]) => ({ name, zones }))
}

/** What the status allows: everything, only name and date, or nothing. */
function lockOf(event: ManagedEvent | undefined, now: number): { all: boolean; sale: boolean; message?: MessageKey } {
  if (!event || event.status === 'DRAFT' || event.status === 'REJECTED') return { all: false, sale: false }
  if (event.status === 'IN_REVIEW') return { all: true, sale: true, message: 'org.lockedReview' }
  if (event.sales.sold > 0) return { all: true, sale: true, message: 'org.lockedSales' }
  if (Date.parse(event.saleClosesAt) <= now) return { all: false, sale: true, message: 'org.lockedClosed' }
  const open = new Date(event.saleOpensAt).getTime() <= now
  return { all: false, sale: true, message: open ? 'org.lockedSale' : 'org.lockedApproved' }
}

function EventForm({ venues, event }: { venues: Venue[]; event?: ManagedEvent }) {
  const { t } = useI18n()
  const navigate = useNavigate()
  const [current, setCurrent] = useState(event)
  const [draft, setDraft] = useState<EventDraft>(() => (event ? draftOf(event) : emptyDraft()))
  // What is stored, to know whether there is something to lose on leaving.
  const stored = useRef(JSON.stringify(draft))
  const leaving = useUnsavedChanges(() => JSON.stringify(draft) !== stored.current)
  const [errors, setErrors] = useState<DraftErrors>({})
  // What happened while the event was being created, on the page of the event that it became.
  const said = useLocation().state as { status?: string; failure?: string } | null
  const [status, setStatus] = useState<string | null>(said?.status ?? null)
  const [failure, setFailure] = useState<string | null>(said?.failure ?? null)
  const [reopened, setReopened] = useState(false)
  const [busy, setBusy] = useState(false)
  const [standPrices, setStandPrices] = useState<Record<string, string>>({})
  const [now] = useState(() => Date.now())
  const venue = venues.find((v) => String(v.id) === draft.venueId)
  const lock = lockOf(current, now)
  const { error: errorText } = useI18n()

  const set = <K extends keyof EventDraft>(key: K, value: EventDraft[K]) => setDraft((d) => ({ ...d, [key]: value }))
  const setZone = (zoneId: number, change: Partial<EventDraft['zones'][number]>) =>
    setDraft((d) => ({ ...d, zones: { ...d.zones, [zoneId]: { ...(d.zones[zoneId] ?? { selected: false, price: '', capacity: '' }), ...change } } }))
  const err = (key: keyof DraftErrors) => (errors[key] ? t(errors[key] as MessageKey) : undefined)
  const describedBy = (id: string, key: keyof DraftErrors) => (errors[key] ? `${id}-error` : undefined)

  /** Saves and returns the stored event, or null when something must be fixed first. */
  const save = async (): Promise<ManagedEvent | null> => {
    const found = validate(draft, venue)
    setErrors(found)
    if (Object.keys(found).length > 0 || !venue) return null
    const body = requestOf(draft, venue, current)
    const saved = current ? await organizer.update(current.id, body) : await organizer.create(body)
    setCurrent(saved)
    stored.current = JSON.stringify(draft)
    return saved
  }

  const run = async (action: () => Promise<void>) => {
    setBusy(true)
    setStatus(null)
    setFailure(null)
    try {
      await action()
    } catch (e) {
      setFailure(errorText(e instanceof ApiError ? e.code : undefined))
    } finally {
      setBusy(false)
    }
  }

  const onSave = () => run(async () => {
    const wasNew = !current
    const saved = await save()
    if (!saved) return
    if (wasNew) navigate(`/organizador/eventos/${saved.id}`, { replace: true })
    else setStatus(t('org.saved'))
  })

  const onSubmit = () => run(async () => {
    const wasNew = !current
    const saved = await save()
    if (!saved) return
    // The event page asks for the saved event again and says how it went.
    const result = await organizer.submit(saved.id).then(
      (sent) => { setCurrent(sent); return { status: t('org.submitted') } },
      (e: unknown) => {
        if (!wasNew) throw e
        return { failure: errorText(e instanceof ApiError ? e.code : undefined) }
      })
    if (wasNew) navigate(`/organizador/eventos/${saved.id}`, { replace: true, state: result })
    else setStatus(t('org.submitted'))
  })

  const canSubmit = !current || current.status === 'DRAFT' || current.status === 'REJECTED'

  /** One price for a whole stand; an empty one takes it off sale. Each section can still be changed afterwards. */
  const setStandPrice = (name: string, zones: Venue['zones'], price: string) => {
    setStandPrices((prices) => ({ ...prices, [name]: price }))
    for (const zone of zones) setZone(zone.id, { selected: price !== '', price })
  }

  const zoneRow = (zone: Venue['zones'][number]) => {
          const value = draft.zones[zone.id] ?? { selected: false, price: '', capacity: '' }
          const zoneError = err(`zone-${zone.id}`)
          return (
            <div key={zone.id} className="zone-editor">
              <label className="checkbox">
                <input type="checkbox" checked={value.selected} onChange={(e) => setZone(zone.id, { selected: e.target.checked })} />
                <span>{zone.name}</span>
              </label>
              <span className="muted zone-editor__type">{zone.type === 'SEATED' ? t('org.numbered') : t('org.general')}</span>
              <input aria-label={t('org.priceOf', { zone: zone.name })} inputMode="decimal" placeholder={t('org.price')} className="input--short" value={value.price}
                disabled={!value.selected} onChange={(e) => setZone(zone.id, { price: e.target.value.replace(',', '.') })}
                aria-invalid={!!zoneError} />
              {zone.type === 'GENERAL' && (
                <input aria-label={t('org.capacityOf', { zone: zone.name })} inputMode="numeric" placeholder={t('org.capacity')} className="input--short" value={value.capacity}
                  disabled={!value.selected} onChange={(e) => setZone(zone.id, { capacity: e.target.value })} aria-invalid={!!zoneError} />
              )}
              {zoneError && <p className="field__error zone-editor__error"><Icon name="alert" size={16} />{zoneError}</p>}
            </div>
          )
  }

  return (
    <div className="org-form">
      <header className="manage__header">
        <h1 className="page__title">{current ? t('org.editTitle') : t('org.newTitle')}</h1>
        {current && <StatusTag status={current.status} />}
      </header>
      {lock.message && <p className="callout callout--info"><Icon name="lock" size={18} />{t(lock.message)}</p>}
      {current?.status === 'REJECTED' && current.rejectionReason && (
        <p className="callout callout--error"><Icon name="info" size={18} />{t('org.reason', { reason: current.rejectionReason })}</p>
      )}
      {current && canReopen(current, now) && (
        <ReopenSale event={current} onReopened={(event) => { setCurrent(event); setDraft(draftOf(event)); stored.current = JSON.stringify(draftOf(event)); setReopened(true) }} />
      )}
      {reopened && <p className="callout callout--ok" role="status"><Icon name="check" size={18} />{t('org.reopened')}</p>}
    <form className="org-form" noValidate onSubmit={(e) => { e.preventDefault(); onSave() }}>
      <fieldset className="card form" disabled={lock.all}>
        <legend className="h3">{t('org.data')}</legend>
        <Field id="name" label={t('org.name')} error={err('name')}>
          <input id="name" value={draft.name} onChange={(e) => set('name', e.target.value)} aria-invalid={!!errors.name} aria-describedby={describedBy('name', 'name')} />
        </Field>
        <div className="form__row">
          <Field id="venue" label={t('org.venue')} error={err('venueId')}>
            <select id="venue" value={draft.venueId} disabled={lock.sale} onChange={(e) => set('venueId', e.target.value)}
              aria-invalid={!!errors.venueId} aria-describedby={describedBy('venue', 'venueId')}>
              <option value="">{t('org.chooseVenue')}</option>
              {venues.map((v) => <option key={v.id} value={v.id}>{v.name}</option>)}
            </select>
          </Field>
          <Field id="category" label={t('org.category')}>
            <select id="category" value={draft.category} disabled={lock.sale} onChange={(e) => set('category', e.target.value as EventDraft['category'])}>
              {CATEGORIES.map((c) => <option key={c} value={c}>{t(`category.${c}`)}</option>)}
            </select>
          </Field>
        </div>
        <div className="form__row">
          <Field id="startsAt" label={t('org.startsAt')} error={err('startsAt')}>
            <input id="startsAt" type="datetime-local" value={draft.startsAt} onChange={(e) => set('startsAt', e.target.value)}
              aria-invalid={!!errors.startsAt} aria-describedby={describedBy('startsAt', 'startsAt')} />
          </Field>
          <Field id="saleOpensAt" label={t('org.opening')} error={err('saleOpensAt')}>
            <input id="saleOpensAt" type="datetime-local" value={draft.saleOpensAt} disabled={lock.sale} onChange={(e) => set('saleOpensAt', e.target.value)}
              aria-invalid={!!errors.saleOpensAt} aria-describedby={describedBy('saleOpensAt', 'saleOpensAt')} />
          </Field>
          <Field id="saleClosesAt" label={t('org.closing')} error={err('saleClosesAt')}>
            <input id="saleClosesAt" type="datetime-local" value={draft.saleClosesAt} disabled={lock.sale} onChange={(e) => set('saleClosesAt', e.target.value)}
              aria-invalid={!!errors.saleClosesAt} aria-describedby={errors.saleClosesAt ? 'saleClosesAt-error' : 'saleClosesAt-hint'} />
            <p id="saleClosesAt-hint" className="hint">{t('org.closingHint')}</p>
          </Field>
        </div>
        <Field id="limit" label={t('org.limit')} error={err('purchaseLimit')}>
          <input id="limit" type="number" min={1} max={10} className="input--short" value={draft.purchaseLimit} disabled={lock.sale}
            onChange={(e) => set('purchaseLimit', e.target.value)}
            aria-invalid={!!errors.purchaseLimit} aria-describedby={describedBy('limit', 'purchaseLimit')} />
        </Field>
      </fieldset>

      <fieldset className="card form" disabled={lock.all || lock.sale}>
        <legend className="h3">{t('org.prices')}</legend>
        {!venue && <p className="hint">{t('org.chooseVenue')}</p>}
        {errors.zones && <p className="field__error" role="alert"><Icon name="alert" size={16} />{t(errors.zones as MessageKey)}</p>}
        {venue && standsOf(venue).map(({ name, zones }) => (zones.length === 1 ? zoneRow(zones[0]) : (
          <div key={name} className="stand-editor">
            <div className="stand-editor__head">
              <label htmlFor={`stand-${name}`}>{t('org.priceOfAll', { zone: name })}</label>
              <input id={`stand-${name}`} inputMode="decimal" className="input--short" value={standPrices[name] ?? ''}
                onChange={(e) => setStandPrice(name, zones, e.target.value.replace(',', '.'))} />
            </div>
            <details open={zones.some((zone) => errors[`zone-${zone.id}`]) || undefined}>
              <summary>{t('org.seeSections', { count: zones.length })}</summary>
              {zones.map(zoneRow)}
            </details>
          </div>
        )))}
      </fieldset>

      {failure && <p className="form-error" role="alert"><Icon name="alert" size={18} />{failure}</p>}
      {status && <p className="callout callout--ok" role="status"><Icon name="check" size={18} />{status}</p>}
      {!lock.all && (
        <div className="form__actions">
          <Button type="submit" variant="secondary" disabled={busy}>{t('org.saveDraft')}</Button>
          {canSubmit && <Button onClick={onSubmit} disabled={busy}>{t('org.submit')}</Button>}
        </div>
      )}
    </form>
      <Dialog open={leaving.state === 'blocked'} title={t('org.leaveTitle')} onClose={() => leaving.reset?.()}
        actions={
          <>
            <Button autoFocus onClick={() => leaving.reset?.()}>{t('org.leaveStay')}</Button>
            <Button variant="danger" onClick={() => leaving.proceed?.()}>{t('org.leaveGo')}</Button>
          </>
        }
      >
        <p className="muted">{t('org.leaveText')}</p>
      </Dialog>
    </div>
  )
}

export default function EventFormPage() {
  const { eventId } = useParams()
  const { t, error } = useI18n()
  useDocumentTitle(eventId ? t('org.editTitle') : t('org.newTitle'))
  const venues = useQuery(organizer.venues, [])
  const event = useQuery((signal) => (eventId ? organizer.event(eventId, signal) : Promise.resolve(undefined)), [eventId])

  const failed = venues.status === 'error' ? venues : event.status === 'error' ? event : null
  return (
    <ManageShell>
      <BackLink to="/organizador" />
      {failed?.error && <ErrorState message={error(failed.error.code)} onRetry={failed.reload} />}
      {!failed && (venues.status !== 'success' || event.status !== 'success') && <Loading />}
      {venues.status === 'success' && event.status === 'success' && (
        <EventForm key={event.data?.id ?? 'new'} venues={venues.data ?? []} event={event.data} />
      )}
    </ManageShell>
  )
}
