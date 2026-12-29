import type { ReactNode } from 'react'
import { NavLink } from 'react-router'
import { useAuth } from '../../app/AuthProvider'
import { useI18n } from '../../app/I18nProvider'
import { Icon } from '../../components/Icon'

/** Organizer and administrator pages: a navigation rail on wide screens, a row of links on phones. */
export function ManageShell({ children }: { children: ReactNode }) {
  const { account } = useAuth()
  const { t } = useI18n()
  const links = account?.role === 'ADMIN'
    ? [{ to: '/admin', icon: 'review' as const, label: t('nav.admin'), end: true }, { to: '/admin/organizadores', icon: 'users' as const, label: t('nav.organizers'), end: false },
      { to: '/admin/sistema', icon: 'pulse' as const, label: t('nav.system'), end: false }]
    : [{ to: '/organizador', icon: 'grid' as const, label: t('nav.organizer'), end: false }]
  return (
    <div className="manage">
      <nav className="manage__rail" aria-label={t('nav.account')}>
        {links.map((link) => (
          <NavLink key={link.to} to={link.to} end={link.end} className="manage__link">
            <Icon name={link.icon} />
            {link.label}
          </NavLink>
        ))}
      </nav>
      <div className="manage__content">{children}</div>
    </div>
  )
}

export function StatusTag({ status }: { status: string }) {
  const { t } = useI18n()
  const map = {
    DRAFT: ['muted', 'draft'], IN_REVIEW: ['brass', 'clock'], APPROVED: ['teal', 'ok'], REJECTED: ['error', 'cross'], CANCELLED: ['error', 'ban'],
  } as const
  const [tone, icon] = map[status as keyof typeof map] ?? map.DRAFT
  return (
    <span className={`tag tag--${tone}`}>
      <Icon name={icon} size={14} />
      {t(`status.${status as keyof typeof map}`)}
    </span>
  )
}
