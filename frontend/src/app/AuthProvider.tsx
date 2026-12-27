import { createContext, use, useCallback, useEffect, useMemo, useState, type ReactNode } from 'react'
import { ApiError, onUnauthorized } from '../api/client'
import { auth } from '../api/endpoints'
import type { Account } from '../api/types'

type Status = 'loading' | 'anonymous' | 'signed-in'

interface Auth {
  status: Status
  account: Account | null
  signIn: (email: string, password: string) => Promise<Account>
  register: (email: string, password: string) => Promise<void>
  signOut: () => Promise<void>
}

const AuthContext = createContext<Auth | null>(null)

/** The session lives in a backend cookie; this only mirrors who is signed in. */
export function AuthProvider({ children }: { children: ReactNode }) {
  const [account, setAccount] = useState<Account | null>(null)
  const [status, setStatus] = useState<Status>('loading')

  useEffect(() => {
    let active = true
    auth
      .me()
      .then((me) => active && (setAccount(me), setStatus('signed-in')))
      .catch(() => active && (setAccount(null), setStatus('anonymous')))
    const stop = onUnauthorized(() => {
      setAccount(null)
      setStatus('anonymous')
    })
    return () => {
      active = false
      stop()
    }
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
      if (!(error instanceof ApiError)) throw error
    }
    setAccount(null)
    setStatus('anonymous')
  }, [])

  const value = useMemo(() => ({ status, account, signIn, register, signOut }), [status, account, signIn, register, signOut])
  return <AuthContext value={value}>{children}</AuthContext>
}

export function useAuth(): Auth {
  const context = use(AuthContext)
  if (!context) throw new Error('useAuth must be used inside AuthProvider')
  return context
}
