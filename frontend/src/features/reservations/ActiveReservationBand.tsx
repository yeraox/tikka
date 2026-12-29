import { Link, useLocation } from 'react-router'
import { useI18n } from '../../app/I18nProvider'
import { Fader } from '../../components/Fader'
import { Icon } from '../../components/Icon'
import { useNow } from '../../hooks/useNow'
import { countdown } from '../../lib/countdown'
import { reservationWindow } from './window'
import { useMyReservations } from './useMyReservations'

/** The way back to an unfinished purchase, on every page but its own: its countdown, or its payment on course. */
export function ActiveReservationBand() {
  const { t } = useI18n()
  const { pathname } = useLocation()
  const { data } = useMyReservations()
  const now = useNow()
  const active = data?.find((r) => r.status === 'PAYING' || Date.parse(r.expiresAt) > now)
  if (!active || pathname === `/reservas/${active.id}` || pathname.startsWith('/pedidos/')) return null
  if (active.status === 'PAYING') {
    // Its clock is stopped while the bank answers: there is no deadline to show.
    return (
      <Link to={`/reservas/${active.id}`} className="band">
        <Icon name="hourglass" size={18} />
        <span className="band__text">{t('order.processing')}</span>
        <span className="band__action">{t('unfinished.see')}</span>
        <Icon name="chevron" size={18} />
      </Link>
    )
  }
  const left = countdown(active.expiresAt, now, reservationWindow(active))
  return (
    <Link to={`/reservas/${active.id}`} className={`band ${left.warning ? 'band--warning' : ''}`}>
      <Icon name="hourglass" size={18} />
      <span className="band__text">
        {t('band.active', { time: left.label })}
        <Fader left={left} windowSeconds={reservationWindow(active)} compact />
      </span>
      <span className="band__action">{t('unfinished.continue')}</span>
      <Icon name="chevron" size={18} />
    </Link>
  )
}
