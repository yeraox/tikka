import { useNavigate } from 'react-router'
import { useAuth } from '../app/AuthProvider'
import { useI18n } from '../app/I18nProvider'
import { Button, ButtonLink } from '../components/Button'
import { ErrorState } from '../components/StateMessage'
import { Icon } from '../components/Icon'
import { homeOf } from '../features/auth/homes'
import { useDocumentTitle } from '../hooks/useDocumentTitle'

function RaisedSeat() {
  return (
    <svg className="error-art" width="150" height="132" viewBox="0 0 170 150" aria-hidden="true">
      <rect x="20" y="134" width="130" height="5" rx="2.5" className="error-art__floor" />
      <rect x="44" y="14" width="82" height="84" rx="18" className="error-art__back" />
      <rect x="22" y="64" width="22" height="58" rx="9" className="error-art__arm" />
      <rect x="126" y="64" width="22" height="58" rx="9" className="error-art__arm" />
      <rect x="56" y="62" width="58" height="50" rx="9" className="error-art__cushion" />
      <rect x="60" y="112" width="6" height="22" className="error-art__leg" />
      <rect x="104" y="112" width="6" height="22" className="error-art__leg" />
      <circle cx="85" cy="38" r="12" className="error-art__plate" />
    </svg>
  )
}

export function NotFoundPage() {
  const { t } = useI18n()
  const navigate = useNavigate()
  useDocumentTitle(t('error.notFound'))
  return (
    <section className="page page--center">
      <RaisedSeat />
      <h1 className="h2">{t('error.notFound')}</h1>
      <p className="muted">{t('error.notFoundText')}</p>
      <div className="stack stack--narrow">
        <ButtonLink to="/eventos" block>{t('error.toCatalog')}</ButtonLink>
        <Button variant="quiet" onClick={() => navigate(-1)}>{t('nav.back')}</Button>
      </div>
    </section>
  )
}

export function ForbiddenPage() {
  const { t } = useI18n()
  const { account } = useAuth()
  useDocumentTitle(t('error.forbidden'))
  return (
    <section className="page page--center">
      <Icon name="lock" size={40} className="state__icon" />
      <h1 className="h2">{t('error.forbidden')}</h1>
      <p className="muted">{t('error.forbiddenText')}</p>
      <ButtonLink to={account ? homeOf(account.role) : '/'}>{t('error.toHome')}</ButtonLink>
    </section>
  )
}

/** A page that breaks while drawing, or whose code can no longer be downloaded after a new version. */
export function BrokenPage() {
  const { t } = useI18n()
  return <ErrorState message={t('code.GENERIC')} onRetry={() => window.location.reload()} />
}

export function UnavailableNotice({ onRetry }: { onRetry: () => void }) {
  const { t } = useI18n()
  return (
    <section className="page page--center" role="alert">
      <Icon name="refresh" size={40} className="state__icon state__icon--error" />
      <h1 className="h2">{t('error.unavailable')}</h1>
      <p className="muted">{t('error.unavailableText')}</p>
      <Button variant="secondary" onClick={onRetry}>{t('retry')}</Button>
    </section>
  )
}
