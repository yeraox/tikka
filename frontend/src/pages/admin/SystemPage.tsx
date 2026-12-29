import { admin } from '../../api/endpoints'
import { useI18n } from '../../app/I18nProvider'
import { Button } from '../../components/Button'
import { Icon } from '../../components/Icon'
import { ErrorState, Loading } from '../../components/StateMessage'
import { ManageShell } from '../../features/manage/ManageShell'
import { useDocumentTitle } from '../../hooks/useDocumentTitle'
import { useQuery } from '../../hooks/useQuery'
import type { MessageKey } from '../../i18n/messages'

const PAYMENTS = ['inProgress', 'unanswered', 'declinedToday', 'refundedToday'] as const

/** Whether everything answers, how payments go and whether any rule of the sale is broken, right now. */
export default function SystemPage() {
  const { t, date } = useI18n()
  useDocumentTitle(t('nav.system'))
  const query = useQuery(admin.system, [])
  const status = query.data

  return (
    <ManageShell>
      <header className="manage__header">
        <h1 className="page__title">{t('nav.system')}</h1>
        {status && <Button variant="secondary" size="sm" disabled={query.status === 'loading'} onClick={query.reload}><Icon name="refresh" size={18} />{t('system.again')}</Button>}
      </header>
      {query.status === 'error' && <ErrorState message={t('system.unreachable')} onRetry={query.reload} />}
      {!status && query.status === 'loading' && <Loading />}
      {status && query.status !== 'error' && (
        <>
          <p className="muted">{t('system.checked', { date: date(status.checkedAt) })}</p>
          <section className="card">
            <h2 className="h3">{t('system.services')}</h2>
            <ul className="checks">
              {status.services.map((s) => (
                <li key={s.name}>
                  <span className="b">{s.name}</span>
                  <span className={s.up ? 'checks__ok' : 'checks__bad'}><Icon name={s.up ? 'ok' : 'cross'} size={18} />{s.up ? t('system.answers', { time: s.millis }) : t('system.down')}</span>
                </li>
              ))}
            </ul>
          </section>
          <section className="card summary" aria-label={t('system.payments')}>
            <h2 className="h3">{t('system.payments')}</h2>
            <dl className="summary__list">
              {PAYMENTS.map((key) => <div key={key} className="summary__main"><dt>{t(`system.${key}`)}</dt><dd className="figure">{status.payments[key]}</dd></div>)}
            </dl>
          </section>
          <section className="card">
            <h2 className="h3">{t('system.rules')}</h2>
            <ul className="checks" aria-label={t('system.rules')}>
              {status.invariants.map(({ rule, broken }) => (
                <li key={rule}>
                  <span>{t(`rule.${rule}` as MessageKey)}</span>
                  <span className={broken ? 'checks__bad' : 'checks__ok'}>
                    <Icon name={broken ? 'cross' : 'ok'} size={18} />{broken ? t(broken === 1 ? 'system.brokenOne' : 'system.broken', { count: broken }) : t('system.holds')}
                  </span>
                </li>
              ))}
            </ul>
          </section>
        </>
      )}
    </ManageShell>
  )
}
