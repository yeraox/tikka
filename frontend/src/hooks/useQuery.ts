import { useCallback, useEffect, useState } from 'react'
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

  useEffect(() => {
    const controller = new AbortController()
    setState((s) => ({ status: 'loading', data: s.data }))
    load(controller.signal).then(
      (data) => !controller.signal.aborted && setState({ status: 'success', data }),
      (error: unknown) => {
        if (controller.signal.aborted) return
        setState((s) => ({ status: 'error', data: s.data, error: error instanceof ApiError ? error : new ApiError(0, 'GENERIC') }))
      },
    )
    return () => controller.abort()
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [...key, round])

  const reload = useCallback(() => setRound((r) => r + 1), [])
  const setData = useCallback((data: T) => setState({ status: 'success', data }), [])
  return { ...state, reload, setData }
}
