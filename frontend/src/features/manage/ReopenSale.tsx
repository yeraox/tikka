import { useId, useState } from 'react'
import { ApiError } from '../../api/client'
import { organizer } from '../../api/endpoints'
import type { ManagedEvent } from '../../api/types'
import { useI18n } from '../../app/I18nProvider'
import { Button } from '../../components/Button'
import { Icon } from '../../components/Icon'
import { fromVenueInput, toVenueInput } from '../../lib/venueTime'
import { closingProblem } from './eventForm'

/** Whether what is left of an event can go on sale again: approved, its last sale over and places left. */
export const canReopen = (event: ManagedEvent, now: number) =>
  event.status === 'APPROVED' && Date.parse(event.saleClosesAt) <= now && Date.parse(event.startsAt) > now
  && event.sales.sold < event.sales.capacity

/** A new sale of a few hours for the places that are left. */
export function ReopenSale({ event, onReopened }: { event: ManagedEvent; onReopened: (event: ManagedEvent) => void }) {
  const { t, error: errorText } = useI18n()
  const id = useId()
  const [opens, setOpens] = useState('')
  const [closes, setCloses] = useState('')
  const [failure, setFailure] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)

  const reopen = async () => {
    const problem = opens ? closingProblem(opens, closes, toVenueInput(event.startsAt)) : 'org.required'
    if (problem) {
      setFailure(t(problem))
      return
    }
    setBusy(true)
    setFailure(null)
    try {
      onReopened(await organizer.reopen(event.id, fromVenueInput(opens), fromVenueInput(closes)))
    } catch (e) {
      setFailure(errorText(e instanceof ApiError ? e.code : undefined))
      setBusy(false)
    }
  }

  return (
    <form className="card form" aria-labelledby={`${id}-title`} noValidate onSubmit={(e) => { e.preventDefault(); void reopen() }}>
      <h2 id={`${id}-title`} className="h3">{t('org.reopenTitle')}</h2>
      <p className="hint">{t('org.reopenHint', { count: event.sales.capacity - event.sales.sold })}</p>
      <div className="form__row">
        <div className="field">
          <label htmlFor={`${id}-opens`}>{t('org.reopenOpens')}</label>
          <input id={`${id}-opens`} type="datetime-local" value={opens} onChange={(e) => setOpens(e.target.value)} />
        </div>
        <div className="field">
          <label htmlFor={`${id}-closes`}>{t('org.reopenCloses')}</label>
          <input id={`${id}-closes`} type="datetime-local" value={closes} onChange={(e) => setCloses(e.target.value)} />
        </div>
      </div>
      {failure && <p className="form-error" role="alert"><Icon name="alert" size={18} />{failure}</p>}
      <div className="form__actions"><Button type="submit" disabled={busy}>{t('org.reopen')}</Button></div>
    </form>
  )
}
