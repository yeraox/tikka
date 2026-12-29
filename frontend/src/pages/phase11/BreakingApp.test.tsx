import { screen, waitFor, within } from '@testing-library/react'
import { http, HttpResponse } from 'msw'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { anEvent, at, buyer, card, catalogList, organizerAccount, problem, session } from '../../test/fixtures'
import { renderApp } from '../../test/render'
import { server } from '../../test/server'

afterEach(() => { vi.restoreAllMocks(); vi.unstubAllGlobals() })

describe('Signing in and out', () => {
  it.each(['/acceso', '/acceso?volver=/acceso', '/acceso/'])('coming back to %s ends at the start, not in a loop', async (back) => {
    session(buyer)
    catalogList([card()])

    const { router } = renderApp(`/acceso?volver=${encodeURIComponent(back)}`)

    expect(await screen.findByRole('link', { name: /Noches de Cámara/ })).toBeInTheDocument()
    expect(router.state.location.pathname).toBe('/')
  })

  it('coming back to a page of another role goes to your own start', async () => {
    session(organizerAccount)
    server.use(http.get('*/api/organizer/events', () => HttpResponse.json([])))

    const { router } = renderApp(`/acceso?volver=${encodeURIComponent('/eventos/1/preferencias')}`)

    await waitFor(() => expect(router.state.location.pathname).toBe('/organizador'))
  })

  it('without network, does not say you are out: the session is still open', async () => {
    session(buyer)
    catalogList([card()])
    server.use(http.post('*/api/auth/logout', () => HttpResponse.error()))

    const { user } = renderApp('/')
    await user.click(await screen.findByRole('button', { name: /menú/i }))
    await user.click(await screen.findByRole('button', { name: 'Cerrar sesión', hidden: true }))

    expect(await screen.findByText(/No hay conexión con el servidor/)).toBeInTheDocument()
    expect(screen.queryByRole('link', { name: 'Entrar' })).not.toBeInTheDocument()
  })

  it('when it cannot be known who you are, offers to try again instead of asking for the password', async () => {
    session(buyer)
    server.use(http.get('*/api/auth/me', () => HttpResponse.json({ status: 503, code: 'RESERVATIONS_UNAVAILABLE' }, { status: 503 })))
    server.use(http.get('*/api/tickets', () => HttpResponse.json([])))

    const { user, router } = renderApp('/entradas')

    const again = await screen.findByRole('button', { name: 'Reintentar' })
    expect(router.state.location.pathname).toBe('/entradas')
    server.use(http.get('*/api/auth/me', () => HttpResponse.json(buyer)))
    await user.click(again)
    expect(await screen.findByRole('heading', { name: 'Mis entradas' })).toBeInTheDocument()
  })

  it('the notices of one person are not left for the next one', async () => {
    session(buyer)
    anEvent()
    catalogList([card()])
    server.use(
      http.post('*/api/events/1/checkout', () => HttpResponse.json({ status: 409, code: 'SALE_CLOSED' }, { status: 409 })),
      http.post('*/api/auth/logout', () => new HttpResponse(null, { status: 204 })),
    )
    const { user } = renderApp('/eventos/1/preferencias')
    await screen.findByText('La venta de este evento ya ha terminado.')
    await user.click(screen.getByRole('button', { name: /menú/i }))
    await user.click(await screen.findByRole('button', { name: 'Cerrar sesión', hidden: true }))

    await waitFor(() => expect(screen.queryByText('La venta de este evento ya ha terminado.')).not.toBeInTheDocument())
  })
})

describe('Leaving on purpose', () => {
  it('from a private page ends at the start, without keeping the way back for the next person', async () => {
    session(buyer)
    catalogList([card()])
    server.use(
      http.get('*/api/tickets', () => HttpResponse.json([])),
      http.post('*/api/auth/logout', () => new HttpResponse(null, { status: 204 })),
    )

    const { user, router } = renderApp('/entradas')
    await screen.findByRole('heading', { name: 'Mis entradas' })
    await user.click(screen.getByRole('button', { name: /menú/i }))
    await user.click(await screen.findByRole('button', { name: 'Cerrar sesión', hidden: true }))

    expect(await screen.findByRole('link', { name: /Noches de Cámara/ })).toBeInTheDocument()
    expect(router.state.location.pathname + router.state.location.search).toBe('/')
  })
})

describe('Another account signed in from another tab', () => {
  it('on coming back, the page is of the new person and shows nothing of the one before', async () => {
    session(buyer)
    const ticket = { code: 'AAAA-BBBB-CCCC', orderId: 'o-1', eventId: 1, eventName: 'Noches de Cámara', startsAt: at(9999), zoneName: 'Pista', row: null, number: null }
    server.use(http.get('*/api/tickets', () => HttpResponse.json([ticket])))
    renderApp('/entradas')
    await screen.findByText('AAAA-BBBB-CCCC')

    session({ ...buyer, id: 99, email: 'other@tikka.test' })
    server.use(http.get('*/api/tickets', () => HttpResponse.json([])))
    document.dispatchEvent(new Event('visibilitychange'))

    expect(await screen.findByText('Aún no tienes entradas')).toBeInTheDocument()
    expect(screen.queryByText('AAAA-BBBB-CCCC')).not.toBeInTheDocument()
  })
})

describe('Addresses that are not of any event', () => {
  it('say that there is no such page', async () => {
    session(null)
    server.use(
      http.get('*/api/events/abc', () => problem(400, 'BAD_REQUEST')),
      http.get('*/api/events/abc/availability', () => problem(400, 'BAD_REQUEST')),
    )

    renderApp('/eventos/abc')

    expect(await screen.findByText('No encontramos esta página')).toBeInTheDocument()
  })
})

describe('Answers that are not from the API', () => {
  it('a page of the proxy instead of JSON is an error like any other, with its retry', async () => {
    session(null)
    server.use(http.get('*/api/events', () => new HttpResponse('<html>502 Bad Gateway</html>', { status: 502, headers: { 'Content-Type': 'text/html' } })))

    renderApp('/')

    expect(await screen.findByRole('button', { name: 'Reintentar' })).toBeInTheDocument()
  })

  it('a page that breaks while drawing says so in our own words', async () => {
    vi.spyOn(console, 'error').mockImplementation(() => {})
    session(null)
    server.use(http.get('*/api/events', () => HttpResponse.json([{ id: 1 }])))

    renderApp('/eventos')

    expect(await screen.findByText('Algo ha fallado. Inténtalo otra vez.')).toBeInTheDocument()
    expect(screen.queryByText(/Unexpected Application Error/)).not.toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Reintentar' })).toBeInTheDocument()
  })

  it('works with the storage of the browser blocked', async () => {
    vi.spyOn(Storage.prototype, 'getItem').mockImplementation(() => { throw new DOMException('denied', 'SecurityError') })
    vi.spyOn(Storage.prototype, 'setItem').mockImplementation(() => { throw new DOMException('denied', 'SecurityError') })
    session(null)
    catalogList([card()])

    renderApp('/')

    expect(await screen.findByRole('link', { name: /Noches de Cámara/ })).toBeInTheDocument()
  })
})

describe('The catalogue', () => {
  it('a sale that opens in ten days gives the date, not the hours left over', async () => {
    session(null)
    catalogList([card({ saleOpensAt: at(60 * 24 * 10 + 60 * 5), saleClosesAt: at(60 * 24 * 10 + 60 * 7), saleState: 'NOT_YET' })])

    renderApp('/eventos')

    const link = await screen.findByRole('link', { name: /Noches de Cámara/ })
    expect(within(link).getByText(/^Abre el /)).toBeInTheDocument()
    expect(within(link).queryByText(/Abre en/)).not.toBeInTheDocument()
  })

  it('finds a name written without its accents', async () => {
    session(null)
    catalogList([card(), card({ id: 2, name: 'Otra cosa' })])

    const { user } = renderApp('/eventos')
    await user.type(await screen.findByRole('searchbox'), 'camara')

    await waitFor(() => expect(screen.queryByRole('link', { name: /Otra cosa/ })).not.toBeInTheDocument())
    expect(screen.getByRole('link', { name: /Noches de Cámara/ })).toBeInTheDocument()
  })
})
