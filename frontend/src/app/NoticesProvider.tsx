import { createContext, use, useCallback, useMemo, useState, type ReactNode } from 'react'

export interface Notice {
  id: number
  tone: 'info' | 'success' | 'warning'
  title: string
  text?: string
  action?: { label: string; to: string }
}

interface Notices {
  notices: Notice[]
  notify: (notice: Omit<Notice, 'id'>) => void
  dismiss: (id: number) => void
  /** They are personal: they go with the person who signs out. */
  clear: () => void
}

const NoticesContext = createContext<Notices | null>(null)
let nextId = 1

/** Personal notices (toasts). They are rendered in an aria-live region by <Toasts />. */
export function NoticesProvider({ children }: { children: ReactNode }) {
  const [notices, setNotices] = useState<Notice[]>([])

  const dismiss = useCallback((id: number) => setNotices((list) => list.filter((n) => n.id !== id)), [])
  const clear = useCallback(() => setNotices([]), [])
  const notify = useCallback((notice: Omit<Notice, 'id'>) => {
    setNotices((list) => [...list.slice(-2), { ...notice, id: nextId++ }])
  }, [])

  const value = useMemo(() => ({ notices, notify, dismiss, clear }), [notices, notify, dismiss, clear])
  return <NoticesContext value={value}>{children}</NoticesContext>
}

export function useNotices(): Notices {
  const context = use(NoticesContext)
  if (!context) throw new Error('useNotices must be used inside NoticesProvider')
  return context
}
