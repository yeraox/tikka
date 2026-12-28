import { useEffect, useState } from 'react'
import { clockOffset } from '../lib/serverClock'

/** The current time by the server's clock, refreshed every `intervalMs` while the component is on screen. */
export function useNow(intervalMs = 1000): number {
  const [now, setNow] = useState(() => Date.now())
  useEffect(() => {
    const id = setInterval(() => setNow(Date.now()), intervalMs)
    return () => clearInterval(id)
  }, [intervalMs])
  return now + clockOffset()
}
