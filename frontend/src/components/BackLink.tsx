import { Link } from 'react-router'
import { useI18n } from '../app/I18nProvider'
import { Icon } from './Icon'

/** "Back" to the previous step: a real link to its URL, so it works the same after a reload. */
export function BackLink({ to, label }: { to: string; label?: string }) {
  const { t } = useI18n()
  return (
    <Link to={to} className="back-link">
      <Icon name="back" size={18} />
      {label ?? t('nav.back')}
    </Link>
  )
}
