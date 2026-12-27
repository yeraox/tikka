import type { ReactNode } from 'react'
import { AuthProvider } from './AuthProvider'
import { I18nProvider } from './I18nProvider'
import { NoticesProvider } from './NoticesProvider'
import { ThemeProvider } from './ThemeProvider'

export function AppProviders({ children }: { children: ReactNode }) {
  return (
    <I18nProvider>
      <ThemeProvider>
        <AuthProvider>
          <NoticesProvider>{children}</NoticesProvider>
        </AuthProvider>
      </ThemeProvider>
    </I18nProvider>
  )
}
