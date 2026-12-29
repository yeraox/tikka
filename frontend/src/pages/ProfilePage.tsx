import { useState } from 'react'
import { ApiError } from '../api/client'
import { auth } from '../api/endpoints'
import { useAuth } from '../app/AuthProvider'
import { useI18n } from '../app/I18nProvider'
import { Button } from '../components/Button'
import { Icon } from '../components/Icon'
import { useDocumentTitle } from '../hooks/useDocumentTitle'

type Result = { ok: boolean; text: string } | null

function Said({ result }: { result: Result }) {
  if (!result) return null
  return <p className={result.ok ? 'callout callout--ok' : 'form-error'} role={result.ok ? 'status' : 'alert'}><Icon name={result.ok ? 'check' : 'alert'} size={18} />{result.text}</p>
}

export default function ProfilePage() {
  const { t, error: errorText } = useI18n()
  const { account, update } = useAuth()
  const [name, setName] = useState(account?.displayName ?? '')
  const [current, setCurrent] = useState('')
  const [next, setNext] = useState('')
  const [named, setNamed] = useState<Result>(null)
  const [changed, setChanged] = useState<Result>(null)
  const [busy, setBusy] = useState(false)
  useDocumentTitle(t('nav.profile'))
  if (!account) return null

  const run = async (action: () => Promise<string>, say: (result: Result) => void) => {
    setBusy(true)
    say(null)
    try {
      say({ ok: true, text: await action() })
    } catch (e) {
      say({ ok: false, text: errorText(e instanceof ApiError ? e.code : undefined) })
    } finally {
      setBusy(false)
    }
  }
  const rename = () => run(async () => {
    update(await auth.rename(name.trim()))
    return t('profile.nameSaved')
  }, setNamed)
  const changePassword = () => {
    // The same rules as when signing up; bcrypt counts bytes, not letters.
    if (next.length < 8 || next.length > 64 || new TextEncoder().encode(next).length > 72) return setChanged({ ok: false, text: t('profile.passwordRules') })
    return run(async () => {
      await auth.changePassword(current, next)
      setCurrent('')
      setNext('')
      return t('profile.passwordChanged')
    }, setChanged)
  }

  return (
    <section className="page page--narrow">
      <header>
        <h1 className="page__title">{t('nav.profile')}</h1>
        <p className="muted">{account.email}</p>
      </header>
      <form className="card form" noValidate onSubmit={(e) => { e.preventDefault(); void rename() }}>
        <div className="field">
          <label htmlFor="display-name">{t('profile.name')}</label>
          <input id="display-name" autoComplete="nickname" maxLength={60} value={name} onChange={(e) => setName(e.target.value)} aria-describedby="display-name-hint" />
          <p id="display-name-hint" className="hint">{t('profile.nameHint')}</p>
        </div>
        <Said result={named} />
        <Button type="submit" disabled={busy}>{t('profile.saveName')}</Button>
      </form>
      <form className="card form" noValidate onSubmit={(e) => { e.preventDefault(); void changePassword() }}>
        {/* For password managers: they save the new password for this account. */}
        <input type="text" autoComplete="username" value={account.email} readOnly hidden />
        <div className="field">
          <label htmlFor="current-password">{t('profile.current')}</label>
          <input id="current-password" type="password" autoComplete="current-password" value={current} onChange={(e) => setCurrent(e.target.value)} />
        </div>
        <div className="field">
          <label htmlFor="new-password">{t('profile.next')}</label>
          <input id="new-password" type="password" autoComplete="new-password" maxLength={64} value={next} onChange={(e) => setNext(e.target.value)} aria-describedby="new-password-hint" />
          <p id="new-password-hint" className="hint">{t('profile.passwordHint')}</p>
        </div>
        <Said result={changed} />
        <Button type="submit" disabled={busy || !current || !next}>{t('profile.changePassword')}</Button>
      </form>
    </section>
  )
}
