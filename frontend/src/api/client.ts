import { learnServerTime } from '../lib/serverClock'

/** An API failure. `code` comes from the ProblemDetail; NETWORK and GENERIC are the client's own. */
export class ApiError extends Error {
  readonly status: number
  readonly code: string
  readonly detail?: string
  /** Extra ProblemDetail properties, such as conflictingEventId. */
  readonly extras: Record<string, unknown>

  constructor(status: number, code: string, detail?: string, extras: Record<string, unknown> = {}) {
    super(`${status} ${code}`)
    this.name = 'ApiError'
    this.status = status
    this.code = code
    this.detail = detail
    this.extras = extras
  }
}

type Listener = () => void
const unauthorizedListeners = new Set<Listener>()

/** Called whenever the API answers 401: the session is over. Returns the unsubscribe function. */
export function onUnauthorized(listener: Listener): () => void {
  unauthorizedListeners.add(listener)
  return () => unauthorizedListeners.delete(listener)
}

function csrfToken(): string | undefined {
  return document.cookie
    .split('; ')
    .find((c) => c.startsWith('XSRF-TOKEN='))
    ?.slice('XSRF-TOKEN='.length)
}

/** What a proxy answers in place of the API is a web page, not JSON. */
function parse(text: string): unknown {
  if (!text) return undefined
  try {
    return JSON.parse(text)
  } catch {
    return undefined
  }
}

async function request<T>(method: string, path: string, body?: unknown, signal?: AbortSignal): Promise<T> {
  const headers: Record<string, string> = { Accept: 'application/json' }
  if (body !== undefined) headers['Content-Type'] = 'application/json'
  if (method !== 'GET') {
    const token = csrfToken()
    if (token) headers['X-XSRF-TOKEN'] = decodeURIComponent(token)
  }
  let response: Response
  let text = ''
  try {
    response = await fetch(new URL(path, window.location.origin), {
      method,
      headers,
      credentials: 'same-origin',
      body: body === undefined ? undefined : JSON.stringify(body),
      signal,
    })
    // The connection can also be lost half-way through the answer.
    if (response.status !== 204) text = await response.text()
  } catch (error) {
    if (error instanceof DOMException && error.name === 'AbortError') throw error
    throw new ApiError(0, 'NETWORK')
  }
  learnServerTime(response.headers.get('Date'))
  if (response.status === 204) return undefined as T
  const data = parse(text)
  if (!response.ok) {
    const problem = (data ?? {}) as { code?: string; detail?: string }
    if (response.status === 401) unauthorizedListeners.forEach((listener) => listener())
    throw new ApiError(response.status, problem.code ?? 'GENERIC', problem.detail, problem as Record<string, unknown>)
  }
  if (text && data === undefined) throw new ApiError(response.status, 'GENERIC')
  return data as T
}

export const api = {
  get: <T>(path: string, signal?: AbortSignal) => request<T>('GET', path, undefined, signal),
  post: <T>(path: string, body?: unknown) => request<T>('POST', path, body),
  put: <T>(path: string, body: unknown) => request<T>('PUT', path, body),
  delete: <T = void>(path: string) => request<T>('DELETE', path),
}
