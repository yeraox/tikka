import { useCallback, useEffect, useRef, useState } from 'react'
import { ApiError } from '../api/client'

export type QueryState<T> =
  | { status: 'loading'; data?: T; error?: undefined }
  | { status: 'success'; data: T; error?: undefined }
  | { status: 'error'; data?: T; error: ApiError }

/**
 * Loads data when `key` changes and cancels the previous request. `reload` asks again
 * keeping the current data on screen (so a refresh does not flash a spinner).
 */
export function useQuery<T>(load: (signal: AbortSignal) => Promise<T>, key: readonly unknown[]) {
  const [state, setState] = useState<QueryState<T>>({ status: 'loading' })
  const [round, setRound] = useState(0)
  const waiting = useRef(false)
  const missed = useRef(false)

  useEffect(() => {
    const controller = new AbortController()
    waiting.current = true
    missed.current = false
    setState((s) => ({ status: 'loading', data: s.data }))
    load(controller.signal).then(
      (data) => {
        if (controller.signal.aborted) return
        waiting.current = false
        setState({ status: 'success', data })
        if (missed.current) setRound((r) => r + 1)
      },
      (error: unknown) => {
        if (controller.signal.aborted) return
        waiting.current = false
        setState((s) => ({ status: 'error', data: s.data, error: error instanceof ApiError ? error : new ApiError(0, 'GENERIC') }))
      },
    )
    return () => controller.abort()
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [...key, round])

  const reload = useCallback(() => setRound((r) => r + 1), [])
  const setData = useCallback((data: T) => setState({ status: 'success', data }), [])
  /** Changes what is loaded. If it is being asked for right now, that answer may be older: it is asked again. */
  const change = useCallback((update: (data: T) => T) => {
    if (waiting.current) missed.current = true
    setState((s) => (s.data === undefined ? s : { ...s, data: update(s.data) } as QueryState<T>))
  }, [])
  return { ...state, reload, setData, change }
}
