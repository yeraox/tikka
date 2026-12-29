import { createContext, use, useCallback, useEffect, useMemo, useState, type ReactNode } from 'react'
import { ApiError, onUnauthorized } from '../api/client'
import { auth } from '../api/endpoints'
import type { Account } from '../api/types'

/** `unknown`: the API did not say, neither yes nor no. */
type Status = 'loading' | 'anonymous' | 'signed-in' | 'unknown'

interface Auth {
  status: Status
  account: Account | null
  signIn: (email: string, password: string) => Promise<Account>
  register: (email: string, password: string) => Promise<void>
  signOut: () => Promise<void>
  /** Asks again who is signed in. */
  check: () => void
  /** After changing something of one's own account. */
  update: (account: Account) => void
}

const AuthContext = createContext<Auth | null>(null)

/** The session lives in a backend cookie; this only mirrors who is signed in. */
export function AuthProvider({ children }: { children: ReactNode }) {
  const [account, setAccount] = useState<Account | null>(null)
  const [status, setStatus] = useState<Status>('loading')
  const [round, setRound] = useState(0)

  useEffect(() => {
    let active = true
    auth
      .me()
      .then((me) => active && (setAccount(me), setStatus('signed-in')))
      .catch((e: unknown) => active
        && (setAccount(null), setStatus(e instanceof ApiError && e.status > 0 && e.status < 500 ? 'anonymous' : 'unknown')))
    const stop = onUnauthorized(() => {
      setAccount(null)
      setStatus('anonymous')
    })
    return () => {
      active = false
      stop()
    }
  }, [round])

  // Someone may have signed in or out in another tab: on coming back to this one, ask again without a word.
  useEffect(() => {
    const comeBack = () => {
      if (document.visibilityState !== 'visible') return
      auth.me().then((me) => {
        setAccount((now) => (now?.id === me.id && now.role === me.role && now.displayName === me.displayName ? now : me))
        setStatus('signed-in')
      }).catch(() => undefined)
    }
    document.addEventListener('visibilitychange', comeBack)
    return () => document.removeEventListener('visibilitychange', comeBack)
  }, [])

  const check = useCallback(() => {
    setStatus('loading')
    setRound((r) => r + 1)
  }, [])

  const signIn = useCallback(async (email: string, password: string) => {
    const me = await auth.login(email, password)
    setAccount(me)
    setStatus('signed-in')
    return me
  }, [])

  const register = useCallback(async (email: string, password: string) => {
    await auth.register(email, password)
  }, [])

  const signOut = useCallback(async () => {
    try {
      await auth.logout()
    } catch (error) {
      // Without an answer the session is still open: saying otherwise would leave it to the next person.
      if (!(error instanceof ApiError) || error.status === 0 || error.status >= 500) throw error
    }
    setAccount(null)
    setStatus('anonymous')
  }, [])

  const value = useMemo(() => ({ status, account, signIn, register, signOut, check, update: setAccount }), [status, account, signIn, register, signOut, check])
  return <AuthContext value={value}>{children}</AuthContext>
}

export function useAuth(): Auth {
  const context = use(AuthContext)
  if (!context) throw new Error('useAuth must be used inside AuthProvider')
  return context
}
