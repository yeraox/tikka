import { Suspense, useEffect, useRef, useState } from 'react'
import { Link, NavLink, Outlet, useLocation, useNavigate } from 'react-router'
import { useAuth } from '../app/AuthProvider'
import { useI18n } from '../app/I18nProvider'
import { useTheme, type ThemeChoice } from '../app/ThemeProvider'
import { ActiveReservationBand } from '../features/reservations/ActiveReservationBand'
import { MeStreamListener } from '../features/reservations/MeStreamListener'
import { LANGS } from '../i18n/messages'
import { homeOf, navOf } from '../features/auth/homes'
import { Wordmark } from './Brand'
import { Icon } from './Icon'
import { Loading } from './StateMessage'
import { Toasts } from './Toasts'

function AccountMenu() {
  const { account } = useAuth()
  const { t, lang, setLang } = useI18n()
  const { choice, setChoice } = useTheme()
  const navigate = useNavigate()
  const menu = useRef<HTMLDivElement>(null)
  const [open, setOpen] = useState(false)
  // Native popover where the browser has it (light dismiss, top layer); a plain hidden panel otherwise.
  const native = typeof HTMLElement !== 'undefined' && 'showPopover' in HTMLElement.prototype
  const close = () => (native ? menu.current?.hidePopover() : setOpen(false))

  return (
    <>
      <button type="button" className="topbar__icon" aria-label={t('nav.menu')} aria-expanded={open} aria-controls="account-menu"
        // The browser opens and closes it: with a click of ours, light dismiss would close it first and we would open it again.
        popoverTarget="account-menu" onClick={native ? undefined : () => setOpen((o) => !o)}>
        <Icon name={account ? 'user' : 'menu'} size={22} />
      </button>
      <div
        id="account-menu"
        className="menu"
        ref={menu}
        {...(native
          ? { popover: 'auto' as const, onToggle: (e: React.ToggleEvent<HTMLDivElement>) => setOpen(e.newState === 'open') }
          : { hidden: !open })}
      >
        {account && (
          <div className="menu__who">
            {account.displayName && <span className="b">{account.displayName}</span>}
            <span className="menu__email">{account.email}</span>
          </div>
        )}
        <nav className="menu__links" aria-label={t('nav.account')}>
          {navOf(account).filter((item) => item.to !== '/').map((item) => (
            <Link key={item.to} to={item.to} onClick={close}><Icon name={item.icon} />{t(item.label)}</Link>
          ))}
          {account && <Link to="/cuenta" onClick={close}><Icon name="user" />{t('nav.profile')}</Link>}
        </nav>
        <fieldset className="menu__group">
          <legend><Icon name="globe" size={16} />{t('lang.label')}</legend>
          <div className="segmented segmented--small">
            {LANGS.map((code) => (
              <label key={code}>
                <input type="radio" name="lang" value={code} checked={lang === code} onChange={() => setLang(code)} />
                <span>{code.toUpperCase()}</span>
              </label>
            ))}
          </div>
        </fieldset>
        <fieldset className="menu__group">
          <legend><Icon name="sun" size={16} />{t('theme.label')}</legend>
          <div className="segmented segmented--small">
            {(['light', 'dark', 'system'] as ThemeChoice[]).map((value) => (
              <label key={value}>
                <input type="radio" name="theme" value={value} checked={choice === value} onChange={() => setChoice(value)} />
                <span>{t(`theme.${value}`)}</span>
              </label>
            ))}
          </div>
        </fieldset>
        {account && (
          <button
            type="button"
            className="menu__signout"
            onClick={() => {
              close()
              void navigate('/salir', { state: { signOut: true } })
            }}
          >
            <Icon name="logout" />
            {t('nav.signOut')}
          </button>
        )}
      </div>
    </>
  )
}

/** On phones, the role's destinations within thumb reach. */
function BottomNav() {
  const { account } = useAuth()
  const { t } = useI18n()
  const { pathname } = useLocation()
  // While buying, the screen belongs to the purchase: its own bar at the bottom and Back at the top.
  if (/^\/eventos\/[^/]+\/(preferencias|plazas)$|^\/reservas\/[^/]+$/.test(pathname)) return null
  return (
    <nav className="bottom-nav" aria-label={t('nav.main')}>
      {navOf(account).map((item) => (
        <NavLink key={item.to} to={item.to} end={item.end} className="bottom-nav__item">
          <Icon name={item.icon} size={22} />
          <span>{t(item.label)}</span>
        </NavLink>
      ))}
    </nav>
  )
}

function TopBar() {
  const { account } = useAuth()
  const { t } = useI18n()
  return (
    <header className="topbar">
      <div className="topbar__inner">
        <Link to={account ? homeOf(account.role) : '/'} className="topbar__brand" aria-label={t('brand.home')}>
          <Wordmark />
        </Link>
        <nav className="topbar__nav" aria-label={t('nav.main')}>
          {navOf(account).filter((item) => item.to !== '/acceso').map((item) => (
            <NavLink key={item.to} to={item.to} end={item.end}>{t(item.label)}</NavLink>
          ))}
        </nav>
        <span className="topbar__spacer" />
        {!account && <Link to="/acceso" className="topbar__signin">{t('nav.signIn')}</Link>}
        <AccountMenu />
      </div>
    </header>
  )
}

/** Moves focus to the main content after each navigation, so screen readers start from the new page. */
function useFocusOnNavigate(target: React.RefObject<HTMLElement | null>) {
  const location = useLocation()
  const first = useRef(true)
  useEffect(() => {
    if (first.current) {
      first.current = false
      return
    }
    target.current?.focus({ preventScroll: true })
    window.scrollTo?.(0, 0)
  }, [location.pathname, target])
}

export function Layout() {
  const { t } = useI18n()
  const main = useRef<HTMLElement>(null)
  useFocusOnNavigate(main)
  return (
    <>
      <a href="#main" className="skip-link">{t('skip')}</a>
      <TopBar />
      <ActiveReservationBand />
      <MeStreamListener />
      <main id="main" ref={main} tabIndex={-1} className="main">
        <Suspense fallback={<Loading />}>
          <Outlet />
        </Suspense>
      </main>
      <BottomNav />
      <Toasts />
    </>
  )
}
