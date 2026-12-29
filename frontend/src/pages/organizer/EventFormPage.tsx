import { useRef, useState, type ReactNode } from 'react'
import { useLocation, useNavigate, useParams } from 'react-router'
import { ApiError } from '../../api/client'
import { organizer } from '../../api/endpoints'
import type { Category, ManagedEvent, Venue } from '../../api/types'
import { useI18n } from '../../app/I18nProvider'
import { BackLink } from '../../components/BackLink'
import { Button } from '../../components/Button'
import { Dialog } from '../../components/Dialog'
import { Icon } from '../../components/Icon'
import { ErrorState, Loading } from '../../components/StateMessage'
import { DateTimeField, proposedClosing, type Taking } from '../../features/manage/DateTimeField'
import { MOST_DATES, categoriesOf, draftOf, emptyDraft, firstDate, longestSale, requestOf, validate, zonesFor, type DraftErrors, type EventDraft } from '../../features/manage/eventForm'
import { EventSummary } from '../../features/manage/EventSummary'
import { PricePlan } from '../../features/manage/OrganizerPlans'
import { ManageShell, StatusTag } from '../../features/manage/ManageShell'
import { useDocumentTitle } from '../../hooks/useDocumentTitle'
import { useUnsavedChanges } from '../../hooks/useUnsavedChanges'
import { useQuery } from '../../hooks/useQuery'
import type { MessageKey } from '../../i18n/messages'
import { coversOf } from '../../lib/covers'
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
function standsOf(zones: Venue['zones']): { name: string; zones: Venue['zones'] }[] {
  const stands = new Map<string, Venue['zones']>()
  for (const zone of zones) {
    const name = standOf(zone.name)
    stands.set(name, [...(stands.get(name) ?? []), zone])
  }
  return [...stands].map(([name, zones]) => ({ name, zones }))
}

/** The price that every section on sale of a stand has, if it is the same in all of them. */
function commonPrice(zones: Venue['zones'], draft: EventDraft): { value: string; several: boolean } {
  const prices = new Set(zones.map((zone) => (draft.zones[zone.id]?.selected ? draft.zones[zone.id].price : '')))
  return prices.size === 1 ? { value: [...prices][0], several: false } : { value: '', several: true }
}

function EventForm({ venues, event, said, onSent }: {
  venues: Venue[]; event?: ManagedEvent; said?: { status?: string; failure?: string } | null; onSent: (event: ManagedEvent, message: string) => void
}) {
  const { t } = useI18n()
  const navigate = useNavigate()
  const [current, setCurrent] = useState(event)
  const [draft, setDraft] = useState<EventDraft>(() => (event ? draftOf(event) : emptyDraft()))
  // What is stored, to know whether there is something to lose on leaving.
  const stored = useRef(JSON.stringify(draft))
  const leaving = useUnsavedChanges(() => JSON.stringify(draft) !== stored.current)
  const [errors, setErrors] = useState<DraftErrors>({})
  const [status, setStatus] = useState<string | null>(said?.status ?? null)
  const [failure, setFailure] = useState<string | null>(said?.failure ?? null)
  const [deleting, setDeleting] = useState(false)
  const [busy, setBusy] = useState(false)
  const [pointed, setPointed] = useState<string | null>(null)
  const venue = venues.find((v) => String(v.id) === draft.venueId)
  const zones = venue ? zonesFor(venue, draft.category) : []
  const atVenue: Taking = { what: 'venue', venueId: venue?.id, minutes: Number(draft.durationMinutes) || 120 }
  const priceInputs = useRef(new Map<string, HTMLInputElement>())
  const { error: errorText } = useI18n()

  const set = <K extends keyof EventDraft>(key: K, value: EventDraft[K]) => setDraft((d) => ({ ...d, [key]: value }))
  const setZone = (zoneId: number, change: Partial<EventDraft['zones'][number]>) =>
    setDraft((d) => ({ ...d, zones: { ...d.zones, [zoneId]: { ...(d.zones[zoneId] ?? { selected: false, price: '', capacity: '' }), ...change } } }))
  const chooseVenue = (venueId: string) => setDraft((d) => {
    const hosted = categoriesOf(venues.find((v) => String(v.id) === venueId))
    return { ...d, venueId, zones: {}, category: hosted.includes(d.category) ? d.category : hosted[0] }
  })
  const setOtherDate = (index: number, value: string) => set('otherDates', draft.otherDates.map((d, i) => (i === index ? value : d)))
  const goToPrice = (zone: string) => {
    const input = priceInputs.current.get(zone)
    input?.closest('details')?.setAttribute('open', '')
    if (input?.disabled) setZone(zones.find((z) => z.name === zone)!.id, { selected: true })
    // Enabled in the next paint, if it was not for sale.
    setTimeout(() => { input?.scrollIntoView?.({ block: 'center' }); input?.focus() })
  }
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
      (sent) => ({ status: t('org.submitted'), sent }),
      (e: unknown) => {
        if (!wasNew) throw e
        return { failure: errorText(e instanceof ApiError ? e.code : undefined), sent: null }
      })
    const { sent, ...outcome } = result
    if (wasNew) navigate(`/organizador/eventos/${saved.id}`, { replace: true, state: outcome })
    else if (sent) onSent(sent, t('org.submitted'))
  })

  const onDelete = () => run(async () => {
    if (!current) return
    setDeleting(false)
    await organizer.remove(current.id)
    stored.current = JSON.stringify(draft)
    navigate('/organizador', { replace: true })
  })

  /** One price for a whole stand; an empty one takes it off sale. Each section can still be changed afterwards. */
  const setStandPrice = (zones: Venue['zones'], price: string) => {
    for (const zone of zones) setZone(zone.id, { selected: price !== '', price })
  }

  const zoneRow = (zone: Venue['zones'][number]) => {
          const value = draft.zones[zone.id] ?? { selected: false, price: '', capacity: '' }
          const zoneError = err(`zone-${zone.id}`)
          return (
            <div key={zone.id} className={`zone-editor ${pointed === zone.name ? 'is-pointed' : ''}`} onPointerEnter={() => setPointed(zone.name)}
              onPointerLeave={() => setPointed(null)} onFocus={() => setPointed(zone.name)} onBlur={() => setPointed(null)}>
              <label className="checkbox">
                <input type="checkbox" checked={value.selected} onChange={(e) => setZone(zone.id, { selected: e.target.checked })} />
                <span>{zone.name}</span>
              </label>
              <span className="muted zone-editor__type">{zone.type === 'SEATED' ? t('org.numbered') : t('org.general')}</span>
              <input ref={(input) => { if (input) priceInputs.current.set(zone.name, input) }} aria-label={t('org.priceOf', { zone: zone.name })} inputMode="decimal" placeholder={t('org.price')} className="input--short" value={value.price}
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
      {current?.status === 'REJECTED' && current.rejectionReason && (
        <p className="callout callout--error"><Icon name="info" size={18} />{t('org.reason', { reason: current.rejectionReason })}</p>
      )}
    <form className="org-form" noValidate onSubmit={(e) => { e.preventDefault(); onSave() }}>
      <fieldset className="card form">
        <legend className="h3">{t('org.data')}</legend>
        <Field id="name" label={t('org.name')} error={err('name')}>
          <input id="name" value={draft.name} onChange={(e) => set('name', e.target.value)} aria-invalid={!!errors.name} aria-describedby={describedBy('name', 'name')} />
        </Field>
        <div className="form__row">
          <Field id="venue" label={t('org.venue')} error={err('venueId')}>
            <select id="venue" value={draft.venueId} onChange={(e) => chooseVenue(e.target.value)}
              aria-invalid={!!errors.venueId} aria-describedby={describedBy('venue', 'venueId')}>
              <option value="">{t('org.chooseVenue')}</option>
              {venues.map((v) => <option key={v.id} value={v.id}>{v.name}</option>)}
            </select>
          </Field>
          <Field id="category" label={t('org.category')}>
            <select id="category" value={draft.category} onChange={(e) => setDraft((d) => ({ ...d, category: e.target.value as Category, cover: null }))}>
              {categoriesOf(venue).map((c) => <option key={c} value={c}>{t(`category.${c}`)}</option>)}
            </select>
          </Field>
        </div>
        <Field id="duration" label={t('org.durationMinutes')} error={err('durationMinutes')}>
          <input id="duration" type="number" min={15} max={1440} step={5} className="input--short" value={draft.durationMinutes}
            onChange={(e) => set('durationMinutes', e.target.value)}
            aria-invalid={!!errors.durationMinutes} aria-describedby={describedBy('duration', 'durationMinutes')} />
        </Field>
        <DateTimeField id="startsAt" label={t('org.startsAt')} value={draft.startsAt} onChange={(value) => set('startsAt', value)}
          taking={atVenue} except={current?.id} error={err('startsAt')} />
        {draft.otherDates.map((date, i) => (
          <DateTimeField key={i} id={`date-${i + 2}`} label={t('org.dateNumber', { number: i + 2 })} value={date} onChange={(value) => setOtherDate(i, value)}
            taking={atVenue} except={current?.id}
            action={<button type="button" className="icon-btn" aria-label={t('org.removeDate', { number: i + 2 })}
              onClick={() => set('otherDates', draft.otherDates.filter((_, j) => j !== i))}><Icon name="close" /></button>} />
        ))}
        {errors.otherDates && <p className="field__error" role="alert"><Icon name="alert" size={16} />{err('otherDates')}</p>}
        {draft.otherDates.length + 1 < MOST_DATES && (
          <div><Button variant="quiet" onClick={() => set('otherDates', [...draft.otherDates, ''])}><Icon name="plus" size={18} />{t('org.addDate')}</Button>
            <p className="hint">{t('org.datesHint')}</p></div>
        )}
        <DateTimeField id="saleOpensAt" label={t('org.opening')} value={draft.saleOpensAt} onChange={(value) => set('saleOpensAt', value)}
          onPick={(value, busy) => set('saleClosesAt', proposedClosing(value, longestSale(draft.otherDates.length + 1), firstDate(draft), busy))}
          taking={{ what: 'sale' }} except={current?.id} error={err('saleOpensAt')} />
        <Field id="saleClosesAt" label={t('org.closing')} error={err('saleClosesAt')}>
          <input id="saleClosesAt" type="datetime-local" value={draft.saleClosesAt} onChange={(e) => set('saleClosesAt', e.target.value)}
            aria-invalid={!!errors.saleClosesAt} aria-describedby={errors.saleClosesAt ? 'saleClosesAt-error' : 'saleClosesAt-hint'} />
          <p id="saleClosesAt-hint" className="hint">{t(draft.otherDates.length ? 'org.saleTooLongDates' : 'org.closingHint')}</p>
        </Field>
        <Field id="limit" label={t('org.limit')} error={err('purchaseLimit')}>
          <input id="limit" type="number" min={1} max={10} className="input--short" value={draft.purchaseLimit}
            onChange={(e) => set('purchaseLimit', e.target.value)}
            aria-invalid={!!errors.purchaseLimit} aria-describedby={describedBy('limit', 'purchaseLimit')} />
        </Field>
        <fieldset className="covers">
          <legend>{t('org.cover')}</legend>
          {coversOf(draft.category).map(({ code, image, number }) => (
            <label key={code} className="covers__one">
              <input type="radio" name="cover" value={code} checked={(draft.cover ?? `${draft.category.toLowerCase()}-1`) === code} onChange={() => set('cover', code)} />
              <img src={image} alt="" width={160} height={90} loading="lazy" />
              <span className="visually-hidden">{t(`category.${draft.category}`)} {number}</span>
            </label>
          ))}
        </fieldset>
      </fieldset>

      <fieldset className="card form">
        <legend className="h3">{t('org.prices')}</legend>
        {!venue && <p className="hint">{t('org.chooseVenue')}</p>}
        {errors.zones && <p className="field__error" role="alert"><Icon name="alert" size={16} />{t(errors.zones as MessageKey)}</p>}
        {venue && <PricePlan venue={venue} category={draft.category} active={pointed} onActive={setPointed} onPick={goToPrice}
          prices={new Map(zones.map((z) => [z.name, draft.zones[z.id]?.selected ? draft.zones[z.id].price : '']))} />}
        {venue && !zones.some((z) => z.type === 'GENERAL') && venue.zones.some((z) => z.type === 'GENERAL') && <p className="hint">{t('org.pitchNotSold')}</p>}
        {venue && standsOf(zones).map(({ name, zones }) => (zones.length === 1 ? zoneRow(zones[0]) : (
          <div key={name} className="stand-editor">
            <div className="stand-editor__head">
              <label htmlFor={`stand-${name}`}>{t('org.priceOfAll', { zone: name })}</label>
              <input id={`stand-${name}`} inputMode="decimal" className="input--short" value={commonPrice(zones, draft).value}
                placeholder={commonPrice(zones, draft).several ? t('org.severalPrices') : undefined}
                onChange={(e) => setStandPrice(zones, e.target.value.replace(',', '.'))} />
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
        <div className="form__actions">
          <Button type="submit" variant="secondary" disabled={busy}>{t('org.saveDraft')}</Button>
          <Button onClick={onSubmit} disabled={busy}>{t('org.submit')}</Button>
          {current && <Button variant="danger" onClick={() => setDeleting(true)} disabled={busy}>{t('org.delete')}</Button>}
        </div>
      <Dialog open={deleting} title={t('org.deleteTitle', { name: current?.name ?? '' })} onClose={() => setDeleting(false)}
        actions={
          <>
            <Button variant="secondary" autoFocus onClick={() => setDeleting(false)}>{t('cancel')}</Button>
            <Button variant="danger" onClick={onDelete}>{t('org.deleteConfirm')}</Button>
          </>
        }
      >
        <p className="muted">{t('org.deleteText')}</p>
      </Dialog>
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

/** An event is a form while it can be changed, and a page to read from the moment it is sent to review. */
function ManagedEventView({ venues, event }: { venues: Venue[]; event?: ManagedEvent }) {
  // What happened while the event was being created, on the page of the event that it became.
  const said = useLocation().state as { status?: string; failure?: string } | null
  const [current, setCurrent] = useState(event)
  const [message, setMessage] = useState(said)
  const change = (next: ManagedEvent, status: string) => { setCurrent(next); setMessage({ status }) }
  return current && current.status !== 'DRAFT' && current.status !== 'REJECTED'
    ? <EventSummary event={current} venue={venues.find((v) => v.id === current.venueId)} said={message?.status} onChange={change} />
    : <EventForm key={current?.status} venues={venues} event={current} said={message} onSent={change} />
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
        <ManagedEventView key={event.data?.id ?? 'new'} venues={venues.data ?? []} event={event.data} />
      )}
    </ManageShell>
  )
}
