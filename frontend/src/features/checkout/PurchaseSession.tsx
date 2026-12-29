import { useEffect, useRef } from 'react'
import { useLocation, useNavigate } from 'react-router'
import { booking } from '../../api/endpoints'
import type { Checkout } from '../../api/types'
import { useI18n } from '../../app/I18nProvider'
import { useNotices } from '../../app/NoticesProvider'
import { Button } from '../../components/Button'
import { Fader } from '../../components/Fader'
import { Icon } from '../../components/Icon'
import { useNow } from '../../hooks/useNow'
import { useQuery } from '../../hooks/useQuery'
import { countdown } from '../../lib/countdown'

const windowOf = (checkout: Checkout) => (checkout.extended ? 900 : 600)

/**
 * Opens (or picks up) the buyer's purchase session for the event: the 10 minutes start when the buyer enters
 * the purchase, not when they reserve. Shows what is left; at zero it says so and goes back to the event.
 */
export function PurchaseSession({ eventId }: { eventId: string }) {
  const { t, error: errorText } = useI18n()
  const { notify } = useNotices()
  const navigate = useNavigate()
  const now = useNow()
  const { state, pathname, search } = useLocation()
  const entering = (state as { entering?: boolean } | null)?.entering === true
  const session = useQuery(async () => {
    if (entering) {
      // Coming from Buy: what was left half-way ends first (unless seats are held), so there are 10 full minutes.
      await booking.leave(eventId).catch(() => undefined)
      navigate(pathname + search, { replace: true, state: null })
    }
    return booking.checkout(eventId)
  }, [eventId])
  const expiredOnce = useRef(false)
  const left = session.data ? countdown(session.data.expiresAt, now, windowOf(session.data)) : null

  useEffect(() => {
    if (!left?.done || expiredOnce.current) return
    expiredOnce.current = true
    notify({ tone: 'warning', title: t('session.over'), text: t('session.overText') })
    navigate(`/eventos/${eventId}`, { replace: true })
  }, [left?.done, eventId, navigate, notify, t])

  const refused = session.error && ['SALE_CLOSED', 'SALE_NOT_OPEN', 'ALREADY_PURCHASED_IN_EVENT'].includes(session.error.code) ? session.error.code : null
  useEffect(() => {
    if (!refused) return
    notify({ tone: 'warning', title: errorText(refused) })
    navigate(`/eventos/${eventId}`, { replace: true })
  }, [refused, eventId, navigate, notify, errorText])

  if (session.status === 'error' && !refused) {
    return (
      <p className="banner banner--offline" role="alert">
        <Icon name="alert" size={18} />{errorText(session.error.code)}
        <Button variant="quiet" size="sm" onClick={session.reload}>{t('retry')}</Button>
      </p>
    )
  }
  if (!session.data || !left) return null
  return (
    <div className={`session ${left.warning ? 'session--warning' : ''}`}>
      <Icon name="hourglass" size={18} />
      <p className="session__label">
        {t('session.label')}
        <span className="session__time" role="timer" aria-label={t('session.label')} aria-live="off">{left.label}</span>
      </p>
      <Fader left={left} windowSeconds={windowOf(session.data)} compact />
    </div>
  )
}
