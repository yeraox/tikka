import { useActionState, useState } from 'react'
import { Navigate, useNavigate, useSearchParams } from 'react-router'
import { ApiError } from '../api/client'
import type { Account } from '../api/types'
import { useAuth } from '../app/AuthProvider'
import { useI18n } from '../app/I18nProvider'
import { Button } from '../components/Button'
import { Icon } from '../components/Icon'
import { useDocumentTitle } from '../hooks/useDocumentTitle'

const DEMO_ACCOUNTS = ['buyer@tikka.test', 'organizer@tikka.test', 'admin@tikka.test']
const DEMO_PASSWORD = 'demo-password'

/** Only same-site paths: never send the person to another site after signing in. */
function safeBack(value: string | null): string | null {
  return value && value.startsWith('/') && !value.startsWith('//') ? value : null
}

function homeFor(account: Account): string {
  if (account.role === 'ORGANIZER') return '/organizador'
  if (account.role === 'ADMIN') return '/admin'
  return '/'
}

export default function AccessPage() {
  const { t, error: errorText } = useI18n()
  const { account: signedIn, signIn, register } = useAuth()
  const navigate = useNavigate()
  const [params] = useSearchParams()
  const [mode, setMode] = useState<'signIn' | 'register'>('signIn')
  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const [visible, setVisible] = useState(false)
  useDocumentTitle(t('access.title'))

  const [error, submit, pending] = useActionState(async () => {
    try {
      if (mode === 'register') await register(email.trim(), password)
      const account = await signIn(email.trim(), password)
      navigate(safeBack(params.get('volver')) ?? homeFor(account), { replace: true, state: { entering: true } })
      return null
    } catch (e) {
      return e instanceof ApiError ? errorText(e.code) : errorText(undefined)
    }
  }, null)

  if (signedIn) return <Navigate to={safeBack(params.get('volver')) ?? homeFor(signedIn)} replace state={{ entering: true }} />

  return (
    <section className="page page--narrow">
      <h1 className="page__title">{t('access.title')}</h1>
      <fieldset className="segmented">
        <legend className="visually-hidden">{t('access.title')}</legend>
        {(['signIn', 'register'] as const).map((value) => (
          <label key={value}>
            <input type="radio" name="mode" checked={mode === value} onChange={() => setMode(value)} />
            <span>{value === 'signIn' ? t('access.signIn') : t('access.register')}</span>
          </label>
        ))}
      </fieldset>
      <form className="card form" action={submit} noValidate>
        <div className="field">
          <label htmlFor="email">{t('access.email')}</label>
          <input id="email" type="email" autoComplete="email" required value={email} onChange={(e) => setEmail(e.target.value)}
            aria-invalid={error ? true : undefined} aria-describedby={error ? 'access-error' : undefined} />
        </div>
        <div className="field">
          <label htmlFor="password">{t('access.password')}</label>
          <div className="input-with-action">
            <input id="password" type={visible ? 'text' : 'password'} required minLength={8} maxLength={64}
              autoComplete={mode === 'signIn' ? 'current-password' : 'new-password'} value={password}
              onChange={(e) => setPassword(e.target.value)} aria-describedby="password-hint" />
            <button type="button" className="input-action" aria-pressed={visible} onClick={() => setVisible((v) => !v)}>
              {visible ? t('access.hide') : t('access.show')}
            </button>
          </div>
          {mode === 'register' && <p id="password-hint" className="hint">{t('access.passwordHint')}</p>}
        </div>
        {error && (
          <p id="access-error" className="form-error" role="alert">
            <Icon name="alert" size={18} />
            {error}
          </p>
        )}
        <Button type="submit" block disabled={pending}>{mode === 'signIn' ? t('access.signIn') : t('access.register')}</Button>
        <p className="hint">{t('access.session')}</p>
      </form>
      <section className="demo" aria-labelledby="demo-title">
        <h2 id="demo-title" className="h3">{t('access.demo')}</h2>
        <div className="chips">
          {DEMO_ACCOUNTS.map((demo) => (
            <button key={demo} type="button" className="chip" onClick={() => { setMode('signIn'); setEmail(demo); setPassword(DEMO_PASSWORD) }}>
              {demo}
            </button>
          ))}
        </div>
        <p className="hint">{t('access.demoHint')}</p>
      </section>
    </section>
  )
}
