import { useState, type ReactNode } from 'react'
import { useNavigate, useParams } from 'react-router'
import { ApiError } from '../../api/client'
import { organizer } from '../../api/endpoints'
import { CATEGORIES, type ManagedEvent, type Venue } from '../../api/types'
import { useI18n } from '../../app/I18nProvider'
import { BackLink } from '../../components/BackLink'
import { Button } from '../../components/Button'
import { Icon } from '../../components/Icon'
import { ErrorState, Loading } from '../../components/StateMessage'
import { draftOf, emptyDraft, requestOf, validate, type DraftErrors, type EventDraft } from '../../features/manage/eventForm'
import { ManageShell, StatusTag } from '../../features/manage/ManageShell'
import { useDocumentTitle } from '../../hooks/useDocumentTitle'
import { useQuery } from '../../hooks/useQuery'
import type { MessageKey } from '../../i18n/messages'

function Field({ id, label, error, children }: { id: string; label: string; error?: string; children: ReactNode }) {
  return (
    <div className="field">
      <label htmlFor={id}>{label}</label>
      {children}
      {error && <p id={`${id}-error`} className="field__error"><Icon name="alert" size={16} />{error}</p>}
    </div>
  )
}

/** What the status allows: everything, only name and date, or nothing. */
function lockOf(event: ManagedEvent | undefined, now: number): { all: boolean; sale: boolean; message?: MessageKey } {
  if (!event || event.status === 'DRAFT' || event.status === 'REJECTED') return { all: false, sale: false }
  if (event.status === 'IN_REVIEW') return { all: true, sale: true, message: 'org.lockedReview' }
  const open = new Date(event.saleOpensAt).getTime() <= now
  return { all: false, sale: true, message: open ? 'org.lockedSale' : 'org.lockedApproved' }
}

function EventForm({ venues, event }: { venues: Venue[]; event?: ManagedEvent }) {
  const { t } = useI18n()
  const navigate = useNavigate()
  const [current, setCurrent] = useState(event)
  const [draft, setDraft] = useState<EventDraft>(() => (event ? draftOf(event) : emptyDraft()))
  const [errors, setErrors] = useState<DraftErrors>({})
  const [status, setStatus] = useState<string | null>(null)
  const [failure, setFailure] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)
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
    const body = requestOf(draft, venue)
    const saved = current ? await organizer.update(current.id, body) : await organizer.create(body)
    setCurrent(saved)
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
    const saved = await save()
    if (!saved) return
    setCurrent(await organizer.submit(saved.id))
    setStatus(t('org.submitted'))
  })

  const canSubmit = !current || current.status === 'DRAFT' || current.status === 'REJECTED'

  return (
    <form className="org-form" noValidate onSubmit={(e) => { e.preventDefault(); onSave() }}>
      <header className="manage__header">
        <h1 className="page__title">{current ? t('org.editTitle') : t('org.newTitle')}</h1>
        {current && <StatusTag status={current.status} />}
      </header>
      {lock.message && <p className="callout callout--info"><Icon name="lock" size={18} />{t(lock.message)}</p>}
      {current?.status === 'REJECTED' && current.rejectionReason && (
        <p className="callout callout--error"><Icon name="info" size={18} />{t('org.reason', { reason: current.rejectionReason })}</p>
      )}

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
        </div>
        <Field id="limit" label={t('org.limit')}>
          <input id="limit" type="number" min={1} max={10} className="input--short" value={draft.purchaseLimit} disabled={lock.sale}
            onChange={(e) => set('purchaseLimit', e.target.value)} />
        </Field>
      </fieldset>

      <fieldset className="card form" disabled={lock.all || lock.sale}>
        <legend className="h3">{t('org.prices')}</legend>
        {!venue && <p className="hint">{t('org.chooseVenue')}</p>}
        {errors.zones && <p className="field__error" role="alert"><Icon name="alert" size={16} />{t(errors.zones as MessageKey)}</p>}
        {venue?.zones.map((zone) => {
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
        })}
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
