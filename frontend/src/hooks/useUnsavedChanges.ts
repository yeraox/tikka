import { useEffect } from 'react'
import { useBlocker } from 'react-router'

/**
 * Stops the way out of a form while `unsaved` says so: other pages wait for an answer (the blocker returned),
 * and closing or reloading the tab is asked by the browser itself. `unsaved` is called when leaving, not before.
 */
export function useUnsavedChanges(unsaved: () => boolean) {
  const blocker = useBlocker(({ currentLocation, nextLocation }) => currentLocation.pathname !== nextLocation.pathname && unsaved())
  useEffect(() => {
    const ask = (event: BeforeUnloadEvent) => {
      if (unsaved()) event.preventDefault()
    }
    window.addEventListener('beforeunload', ask)
    return () => window.removeEventListener('beforeunload', ask)
  })
  return blocker
}
