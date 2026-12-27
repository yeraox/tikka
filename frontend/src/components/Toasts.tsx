import { Link } from 'react-router'
import { useI18n } from '../app/I18nProvider'
import { useNotices } from '../app/NoticesProvider'
import { Icon } from './Icon'

const ICON = { info: 'info', success: 'ok', warning: 'clock' } as const

/** Personal notices, announced politely to screen readers. */
export function Toasts() {
  const { notices, dismiss } = useNotices()
  const { t } = useI18n()
  return (
    <div className="toasts" role="status" aria-live="polite">
      {notices.map((notice) => (
        <div key={notice.id} className={`toast toast--${notice.tone}`}>
          <Icon name={ICON[notice.tone]} className="toast__icon" />
          <div className="toast__body">
            <p className="toast__title">{notice.title}</p>
            {notice.text && <p className="toast__text">{notice.text}</p>}
            {notice.action && (
              <Link className="btn btn--primary btn--sm toast__action" to={notice.action.to} onClick={() => dismiss(notice.id)}>
                {notice.action.label}
              </Link>
            )}
          </div>
          <button type="button" className="icon-btn" onClick={() => dismiss(notice.id)} aria-label={t('close')}>
            <Icon name="close" size={18} />
          </button>
        </div>
      ))}
    </div>
  )
}
