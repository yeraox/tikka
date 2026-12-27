import type { ReactNode } from 'react'
import { useI18n } from '../app/I18nProvider'
import { Button } from './Button'
import { Icon, type IconName } from './Icon'

export function Loading() {
  const { t } = useI18n()
  return (
    <div className="state state--loading" role="status">
      <span className="spinner" aria-hidden="true" />
      <span>{t('loading')}</span>
    </div>
  )
}

/** An error the person can recover from: what happened and a way to try again. */
export function ErrorState({ message, onRetry }: { message: string; onRetry?: () => void }) {
  const { t } = useI18n()
  return (
    <div className="state" role="alert">
      <Icon name="alert" size={28} className="state__icon state__icon--error" />
      <p>{message}</p>
      {onRetry && (
        <Button variant="secondary" onClick={onRetry}>
          <Icon name="refresh" size={18} />
          {t('retry')}
        </Button>
      )}
    </div>
  )
}

export function EmptyState({ icon = 'info', title, children }: { icon?: IconName; title: string; children?: ReactNode }) {
  return (
    <div className="state">
      <Icon name={icon} size={28} className="state__icon" />
      <p className="state__title">{title}</p>
      {children}
    </div>
  )
}
