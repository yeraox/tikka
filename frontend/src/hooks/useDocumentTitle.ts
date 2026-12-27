import { useEffect } from 'react'

/** "Page · Tikka" in the browser tab. */
export function useDocumentTitle(title: string | undefined) {
  useEffect(() => {
    document.title = title ? `${title} · Tikka` : 'Tikka'
  }, [title])
}
