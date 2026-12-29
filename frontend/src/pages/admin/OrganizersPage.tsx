import { useActionState } from 'react'
import { ErrorState, Loading } from '../../components/StateMessage'
import type { EventStatus } from '../../api/types'
import { useQuery } from '../../hooks/useQuery'
import { ApiError } from '../../api/client'
import { admin } from '../../api/endpoints'
import { useI18n } from '../../app/I18nProvider'
import { Button } from '../../components/Button'
import { Icon } from '../../components/Icon'
import { ManageShell } from '../../features/manage/ManageShell'
import { useDocumentTitle } from '../../hooks/useDocumentTitle'

type Result = { ok: true; text: string } | { ok: false; text: string } | null

export default function OrganizersPage() {
  const { t, date, error } = useI18n()
  const query = useQuery(admin.organizers, [])
  useDocumentTitle(t('admin.organizersTitle'))
  const [result, grant, pending] = useActionState<Result, FormData>(async (_previous, form) => {
    const email = String(form.get('email') ?? '').trim()
    try {
      const granted = await admin.grant(email)
      query.reload()
      return { ok: true, text: t('admin.granted', { email: granted.email }) }
    } catch (e) {
      return { ok: false, text: error(e instanceof ApiError ? e.code : undefined) }
    }
  }, null)

  return (
    <ManageShell>
      <h1 className="page__title">{t('admin.organizersTitle')}</h1>
      <form action={grant} className="card form form--narrow">
        <h2 className="h3">{t('admin.grantTitle')}</h2>
        <div className="field">
          <label htmlFor="grant-email">{t('admin.grantEmail')}</label>
          <input id="grant-email" name="email" type="email" required autoComplete="off" spellCheck={false}
            aria-describedby={result ? 'grant-result' : undefined} aria-invalid={result?.ok === false} />
        </div>
        {result && (
          <p id="grant-result" className={result.ok ? 'callout callout--ok' : 'form-error'} role={result.ok ? 'status' : 'alert'}>
            <Icon name={result.ok ? 'check' : 'alert'} size={18} />{result.text}
          </p>
        )}
        <Button type="submit" disabled={pending}>{t('admin.grant')}</Button>
      </form>
      {query.status === 'error' && <ErrorState message={error(query.error.code)} onRetry={query.reload} />}
      {!query.data && query.status === 'loading' && <Loading />}
      {query.data && query.data.length > 0 && (
        <div className="table-wrap card">
          <table className="table table--cards" aria-label={t('admin.organizersTitle')}>
            <thead><tr><th scope="col">{t('admin.organizer')}</th><th scope="col">{t('nav.events')}</th><th scope="col">{t('admin.lastSeen')}</th></tr></thead>
            <tbody>
              {query.data.map((o) => {
                const counts = Object.entries(o.events) as [EventStatus, number][]
                return (
                  <tr key={o.id}>
                    <th scope="row">{o.displayName && <>{o.displayName} <br /></>}<span className={o.displayName ? 'muted' : ''}>{o.email}</span></th>
                    <td data-label={t('nav.events')}>{counts.length === 0 ? '—' : counts.map(([status, count]) => `${count} ${t(`status.${status}`)}`).join(' · ')}</td>
                    <td data-label={t('admin.lastSeen')}>{o.lastSeenAt ? date(o.lastSeenAt) : t('admin.never')}</td>
                  </tr>
                )
              })}
            </tbody>
          </table>
        </div>
      )}
    </ManageShell>
  )
}
