import { Link, useLocation } from 'react-router'
import { useI18n } from '../../app/I18nProvider'
import { Fader } from '../../components/Fader'
import { Icon } from '../../components/Icon'
import { useNow } from '../../hooks/useNow'
import { countdown } from '../../lib/countdown'
import { reservationWindow } from './window'
import { useMyReservations } from './useMyReservations'

/** A persistent band with the countdown of the reservation in progress, on every page but its own. */
export function ActiveReservationBand() {
  const { t } = useI18n()
  const { pathname } = useLocation()
  const { data } = useMyReservations()
  const now = useNow()
  const active = data?.find((r) => r.status === 'HELD' && Date.parse(r.expiresAt) > now)
  if (!active || pathname === `/reservas/${active.id}` || pathname.startsWith('/pedidos/')) return null
  const left = countdown(active.expiresAt, now, reservationWindow(active))
  return (
    <Link to={`/reservas/${active.id}`} className={`band ${left.warning ? 'band--warning' : ''}`}>
      <Icon name="hourglass" size={18} />
      <span className="band__text">
        {t('band.active', { time: left.label })}
        <Fader left={left} windowSeconds={reservationWindow(active)} compact />
      </span>
      <span className="band__action">{t('myres.continue')}</span>
      <Icon name="chevron" size={18} />
    </Link>
  )
}
