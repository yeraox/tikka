import { useEffect, useRef, useState } from 'react'

export interface SeatsChange { zoneId: number; status: 'HELD' | 'FREE' | 'SOLD'; seatIds: number[] }
export interface PlacesChange { zoneId: number; held: number; sold: number }

/**
 * Live availability of an event (/api/events/:id/stream). `online` is false while the connection is
 * down, so the page can say the map is not live. Reserving does not depend on it: the API has the last word.
 */
const RETRY_MS = 5000

export function useEventStream(eventId: string, handlers: { seats?: (c: SeatsChange) => void; places?: (c: PlacesChange) => void; reconnected?: () => void }) {
  const [online, setOnline] = useState(true)
  const latest = useRef(handlers)
  useEffect(() => {
    latest.current = handlers
  })

  useEffect(() => {
    if (typeof EventSource === 'undefined') return
    let source: EventSource
    let retry: ReturnType<typeof setTimeout> | undefined
    let lost = false
    const goOffline = () => {
      lost = true
      setOnline(false)
    }
    const open = () => {
      source = new EventSource(`/api/events/${eventId}/stream`, { withCredentials: true })
      source.addEventListener('ready', () => {
        setOnline(true)
        if (lost) latest.current.reconnected?.()
        lost = false
      })
      source.addEventListener('seats', (m) => latest.current.seats?.(JSON.parse((m as MessageEvent<string>).data) as SeatsChange))
      source.addEventListener('places', (m) => latest.current.places?.(JSON.parse((m as MessageEvent<string>).data) as PlacesChange))
      source.onerror = () => {
        goOffline()
        // The browser reconnects a connection that drops, but gives up for good on one that is refused (429, 503).
        if (source.readyState === EventSource.CLOSED) {
          clearTimeout(retry)
          retry = setTimeout(open, RETRY_MS)
        }
      }
    }
    // The connection may survive a short loss of network without saying "ready" again: a new one does say it.
    const comeBack = () => {
      if (!lost) return
      clearTimeout(retry)
      source.close()
      open()
    }
    open()
    window.addEventListener('offline', goOffline)
    window.addEventListener('online', comeBack)
    return () => {
      clearTimeout(retry)
      source.close()
      window.removeEventListener('offline', goOffline)
      window.removeEventListener('online', comeBack)
    }
  }, [eventId])

  return online
}
