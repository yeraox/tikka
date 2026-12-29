import { createContext, use, useCallback, useEffect, useMemo, useState, type ReactNode } from 'react'
import { translate, type Lang, type MessageKey } from '../i18n/messages'
import { errorMessage } from '../lib/errors'
import { storage } from '../lib/storage'
import { formatEventDate, formatPrice } from '../lib/format'

interface I18n {
  lang: Lang
  setLang: (lang: Lang) => void
  t: (key: MessageKey, vars?: Record<string, string | number>) => string
  price: (amount: string | number) => string
  date: (iso: string) => string
  error: (code: string | undefined) => string
}

const I18nContext = createContext<I18n | null>(null)
const STORAGE_KEY = 'tikka.lang'

function initialLang(): Lang {
  const saved = storage.get(STORAGE_KEY)
  if (saved === 'es' || saved === 'en') return saved
  return 'es'
}

export function I18nProvider({ children }: { children: ReactNode }) {
  const [lang, setLangState] = useState<Lang>(initialLang)

  useEffect(() => {
    document.documentElement.lang = lang
  }, [lang])

  const setLang = useCallback((next: Lang) => {
    storage.set(STORAGE_KEY, next)
    setLangState(next)
  }, [])

  const value = useMemo<I18n>(
    () => ({
      lang,
      setLang,
      t: (key, vars) => translate(lang, key, vars),
      price: (amount) => formatPrice(amount, lang),
      date: (iso) => formatEventDate(iso, lang),
      error: (code) => errorMessage(code, lang),
    }),
    [lang, setLang],
  )
  return <I18nContext value={value}>{children}</I18nContext>
}

export function useI18n(): I18n {
  const context = use(I18nContext)
  if (!context) throw new Error('useI18n must be used inside I18nProvider')
  return context
}
