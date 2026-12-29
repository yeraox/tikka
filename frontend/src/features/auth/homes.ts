import type { Account, Role } from '../../api/types'
import type { IconName } from '../../components/Icon'
import type { MessageKey } from '../../i18n/messages'

export const homeOf = (role: Role) => (role === 'ORGANIZER' ? '/organizador' : role === 'ADMIN' ? '/admin' : '/')

/** Whether a page is of the part of the site that a role uses. */
export const isFor = (role: Role, path: string) => {
  const area = /^\/organizador(\/|$)/.test(path) ? 'ORGANIZER' : /^\/admin(\/|$)/.test(path) ? 'ADMIN' : 'BUYER'
  return area === role
}

export interface NavItem {
  to: string
  label: MessageKey
  icon: IconName
  end?: boolean
}

/** The destinations of each role, the same in the top bar and in the phone's bottom bar. */
export function navOf(account: Account | null): NavItem[] {
  switch (account?.role) {
    case 'ORGANIZER':
      return [
        { to: '/organizador', label: 'nav.organizer', icon: 'grid', end: true },
        { to: '/organizador/eventos/nuevo', label: 'nav.newEvent', icon: 'plus' },
      ]
    case 'ADMIN':
      return [
        { to: '/admin', label: 'nav.admin', icon: 'review', end: true },
        { to: '/admin/organizadores', label: 'nav.organizers', icon: 'users' },
        { to: '/admin/sistema', label: 'nav.system', icon: 'pulse' },
      ]
    case 'BUYER':
      return [
        { to: '/', label: 'nav.home', icon: 'home', end: true },
        { to: '/eventos', label: 'nav.events', icon: 'grid', end: true },
        { to: '/entradas', label: 'nav.tickets', icon: 'ticket' },
      ]
    default:
      return [
        { to: '/', label: 'nav.home', icon: 'home', end: true },
        { to: '/eventos', label: 'nav.events', icon: 'grid', end: true },
        { to: '/acceso', label: 'nav.signIn', icon: 'user' },
      ]
  }
}
