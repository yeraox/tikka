import { http, HttpResponse } from 'msw'
import { describe, expect, it, vi } from 'vitest'
import { server } from '../test/server'
import { api, ApiError, onUnauthorized } from './client'

describe('api client', () => {
  it('reads JSON answers', async () => {
    server.use(http.get('*/api/events', () => HttpResponse.json([{ id: 1, name: 'Noches de Cámara' }])))

    await expect(api.get('/api/events')).resolves.toEqual([{ id: 1, name: 'Noches de Cámara' }])
  })

  it('sends the CSRF token from the cookie and the body as JSON on writes', async () => {
    document.cookie = 'XSRF-TOKEN=abc123; path=/'
    let seen: { token: string | null; type: string | null; body: unknown } | undefined
    server.use(
      http.post('*/api/auth/login', async ({ request }) => {
        seen = { token: request.headers.get('X-XSRF-TOKEN'), type: request.headers.get('Content-Type'), body: await request.json() }
        return HttpResponse.json({ id: 7, email: 'a@b.c', role: 'BUYER' })
      }),
    )

    await api.post('/api/auth/login', { email: 'a@b.c', password: 'secret123' })

    expect(seen).toEqual({ token: 'abc123', type: 'application/json', body: { email: 'a@b.c', password: 'secret123' } })
  })

  it('turns a ProblemDetail into an error with its status and code', async () => {
    server.use(
      http.post('*/api/events/1/reservations', () =>
        HttpResponse.json({ status: 409, title: 'Conflict', code: 'SEATS_UNAVAILABLE' }, { status: 409, headers: { 'Content-Type': 'application/problem+json' } }),
      ),
    )

    const error = await api.post('/api/events/1/reservations', {}).catch((e: unknown) => e)

    expect(error).toBeInstanceOf(ApiError)
    expect(error).toMatchObject({ status: 409, code: 'SEATS_UNAVAILABLE' })
  })

  it('tells the listeners that the session is over on a 401', async () => {
    server.use(http.get('*/api/reservations', () => HttpResponse.json({ status: 401, code: 'AUTHENTICATION_REQUIRED' }, { status: 401 })))
    const listener = vi.fn()
    const stop = onUnauthorized(listener)

    await expect(api.get('/api/reservations')).rejects.toMatchObject({ status: 401, code: 'AUTHENTICATION_REQUIRED' })

    expect(listener).toHaveBeenCalledOnce()
    stop()
  })

  it('reports a network failure with the NETWORK code', async () => {
    server.use(http.get('*/api/events', () => HttpResponse.error()))

    await expect(api.get('/api/events')).rejects.toMatchObject({ status: 0, code: 'NETWORK' })
  })

  it('resolves to nothing on 204 No Content', async () => {
    server.use(http.delete('*/api/reservations/r1', () => new HttpResponse(null, { status: 204 })))

    await expect(api.delete('/api/reservations/r1')).resolves.toBeUndefined()
  })
})
