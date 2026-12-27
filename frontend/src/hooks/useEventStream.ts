import { useEffect, useRef, useState } from 'react'

export interface SeatsChange { zoneId: number; status: 'HELD' | 'FREE' | 'SOLD'; seatIds: number[] }
export interface PlacesChange { zoneId: number; held: number; sold: number }

/**
 * Live availability of an event (/api/events/:id/stream). `online` is false while the connection is
 * down, so the page can say the map is not live and block reserving with stale data.
 */
export function useEventStream(eventId: string, handlers: { seats?: (c: SeatsChange) => void; places?: (c: PlacesChange) => void }) {
  const [online, setOnline] = useState(true)
  const latest = useRef(handlers)
  useEffect(() => {
    latest.current = handlers
  })

  useEffect(() => {
    if (typeof EventSource === 'undefined') return
    const source = new EventSource(`/api/events/${eventId}/stream`, { withCredentials: true })
    source.addEventListener('ready', () => setOnline(true))
    source.addEventListener('seats', (m) => latest.current.seats?.(JSON.parse((m as MessageEvent<string>).data) as SeatsChange))
    source.addEventListener('places', (m) => latest.current.places?.(JSON.parse((m as MessageEvent<string>).data) as PlacesChange))
    source.onerror = () => setOnline(false)
    const goOffline = () => setOnline(false)
    window.addEventListener('offline', goOffline)
    return () => {
      source.close()
      window.removeEventListener('offline', goOffline)
    }
  }, [eventId])

  return online
}
