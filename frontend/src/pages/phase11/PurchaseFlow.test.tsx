import { act, screen, waitFor, within } from '@testing-library/react'
import { http, HttpResponse } from 'msw'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { anEvent, at, buyer, organizerAccount, problem, seat, session } from '../../test/fixtures'
import { renderApp } from '../../test/render'
import { server } from '../../test/server'

const heldReservation = { id: 'r-1', eventId: 1, zoneId: 13, seatIds: [], quantity: 2, expiresAt: at(8), extended: false, status: 'HELD' }
const order = { id: 'o-1', reservationId: 'r-1', eventId: 1, zoneId: 13, quantity: 2, amount: '56.00', cardLast4: '4242', tickets: [] }

function recommendations(list: unknown[] = []) {
  server.use(http.get('*/api/events/1/recommendations', () => HttpResponse.json(list)))
}

describe('Entering and leaving the purchase', () => {
  it('pressing Buy ends the purchase left half-way before entering, so the clock starts again', async () => {
    session(buyer)
    anEvent()
    const calls: string[] = []
    server.use(
      http.delete('*/api/events/1/checkout', () => { calls.push('leave'); return new HttpResponse(null, { status: 204 }) }),
      http.post('*/api/events/1/checkout', () => { calls.push('enter'); return HttpResponse.json({ eventId: 1, expiresAt: at(10), extended: false }) }),
    )

    const { user } = renderApp('/eventos/1')
    await user.click(await screen.findByRole('link', { name: 'Comprar entradas' }))

    await screen.findByRole('timer', { name: 'Tiempo para comprar' })
    expect(calls.slice(0, 2)).toEqual(['leave', 'enter'])
  })

  it('the countdown follows the clock of the server, not the one of the device', async () => {
    session(buyer)
    anEvent()
    const serverNow = Date.now() - 3 * 60_000
    server.use(http.post('*/api/events/1/checkout', () => HttpResponse.json(
      { eventId: 1, expiresAt: new Date(serverNow + 600_000).toISOString(), extended: false },
      { headers: { Date: new Date(serverNow).toUTCString() } })))

    renderApp('/eventos/1/preferencias')

    await waitFor(() => expect(screen.getByRole('timer', { name: 'Tiempo para comprar' })).toHaveTextContent(/10:00|09:5\d/))
  })

  it('when the sale has closed, says so and goes back to the event', async () => {
    session(buyer)
    anEvent()
    server.use(http.post('*/api/events/1/checkout', () => problem(409, 'SALE_CLOSED')))

    const { router } = renderApp('/eventos/1/preferencias')

    await waitFor(() => expect(router.state.location.pathname).toBe('/eventos/1'))
    expect(await screen.findByText('La venta de este evento ya ha terminado.')).toBeInTheDocument()
  })

  it('when the time ran out while reserving, says why it goes back', async () => {
    session(buyer)
    anEvent()
    recommendations()
    server.use(http.post('*/api/events/1/reservations', () => problem(409, 'CHECKOUT_EXPIRED')))

    const { user, router } = renderApp('/eventos/1/plazas?cantidad=2')
    await user.click(await screen.findByRole('button', { name: /^Pista,.*libres/ }))
    await user.click(await screen.findByRole('button', { name: 'Reservar 2 entradas' }))

    await waitFor(() => expect(router.state.location.pathname).toBe('/eventos/1'))
    expect(await screen.findByText('Se acabó tu tiempo para comprar')).toBeInTheDocument()
  })
})

describe('An event that has started', () => {
  it('says the sale is over instead of offering to buy', async () => {
    session(buyer)
    anEvent({ startsAt: at(-5), saleClosesAt: at(-5) })

    renderApp('/eventos/1')

    expect(await screen.findByRole('button', { name: 'Venta cerrada' })).toBeDisabled()
    expect(screen.queryByRole('link', { name: 'Comprar entradas' })).not.toBeInTheDocument()
  })

  it('a sale that opens in ten days is counted in days, not in 240 hours', async () => {
    session(buyer)
    anEvent({ saleOpensAt: at(60 * 24 * 10 + 90), startsAt: at(60 * 24 * 40) })

    renderApp('/eventos/1')

    expect(await screen.findByText('Días')).toBeInTheDocument()
    expect(screen.getByRole('timer')).toHaveTextContent(/^10\s*Días\s*01\s*Horas/)
  })
})

describe('Choosing seats', () => {
  it('the budget chosen per ticket is asked for as the total the API expects', async () => {
    session(buyer)
    anEvent()
    let asked: string | null = null
    server.use(http.get('*/api/events/1/recommendations', ({ request }) => {
      asked = new URL(request.url).searchParams.get('budget')
      return HttpResponse.json([])
    }))

    renderApp('/eventos/1/plazas?cantidad=2&presupuesto=60')

    await waitFor(() => expect(asked).toBe('120'))
  })

  it('never offers more tickets than the limit, whatever the address says', async () => {
    session(buyer)
    anEvent({ purchaseLimit: 3 })
    let asked: string | null = null
    server.use(http.get('*/api/events/1/recommendations', ({ request }) => {
      asked = new URL(request.url).searchParams.get('quantity')
      return HttpResponse.json([])
    }))

    const { user } = renderApp('/eventos/1/plazas?cantidad=9')
    await user.click(await screen.findByRole('button', { name: /^Pista,.*libres/ }))

    expect(await screen.findByRole('button', { name: 'Reservar 3 entradas' })).toBeInTheDocument()
    expect(asked).toBe('3')
  })
})

describe('Live seats', () => {
  class FakeStream extends EventTarget {
    static last: FakeStream | undefined
    onerror: (() => void) | null = null
    url: string
    constructor(url: string) {
      super()
      this.url = url
      if (url.includes('/events/')) FakeStream.last = this
    }
    close() {}
    say(type: string, data: unknown = {}) { act(() => { this.dispatchEvent(new MessageEvent(type, { data: JSON.stringify(data) })) }) }
  }
  afterEach(() => { vi.unstubAllGlobals(); FakeStream.last = undefined })

  it('after losing the connection, asks for the seats again: it may have missed changes', async () => {
    vi.stubGlobal('EventSource', FakeStream)
    session(buyer)
    anEvent()
    recommendations()
    let taken = false
    server.use(http.get('*/api/events/1/zones/11/seats', () => HttpResponse.json([seat(612, 'F', 12, taken ? 'SOLD' : 'FREE')])))

    const { user } = renderApp('/eventos/1/plazas?cantidad=1')
    await user.click(await screen.findByRole('button', { name: /^Platea,.*libres/ }))
    await screen.findByRole('button', { name: 'Platea, fila F, asiento 12, libre' })
    act(() => FakeStream.last!.onerror?.())
    expect(await screen.findByText(/Sin conexión/)).toBeInTheDocument()
    taken = true
    FakeStream.last!.say('ready')

    expect(await screen.findByRole('button', { name: 'Platea, fila F, asiento 12, ocupado' })).toBeDisabled()
  })

  it('the free seats of the plan change while you look at it', async () => {
    vi.stubGlobal('EventSource', FakeStream)
    session(buyer)
    anEvent({}, { 11: [120, 60] })
    recommendations()

    renderApp('/eventos/1/plazas?cantidad=2')
    await screen.findByRole('button', { name: /^Platea,.*60 libres/ })
    server.use(http.get('*/api/events/1/availability', () => HttpResponse.json([{ zoneId: 11, capacity: 120, available: 58 }])))
    FakeStream.last!.say('seats', { zoneId: 11, status: 'HELD', seatIds: [611, 612] })

    expect(await screen.findByRole('button', { name: /^Platea,.*58 libres/ })).toBeInTheDocument()
  })

  it('the places left in an open general zone change when someone else reserves (case 91)', async () => {
    vi.stubGlobal('EventSource', FakeStream)
    session(buyer)
    anEvent({}, { 13: [350, 348] })
    recommendations()

    const { user } = renderApp('/eventos/1/plazas?cantidad=2')
    await user.click(await screen.findByRole('button', { name: /^Pista,.*libres/ }))
    await screen.findByText('Quedan 348 de 350')
    server.use(
      http.get('*/api/events/1/availability', () => HttpResponse.json([{ zoneId: 13, capacity: 350, available: 344 }])),
      http.get('*/api/events/1/zones/13/availability', () => HttpResponse.json({ capacity: 350, available: 344 })),
    )
    FakeStream.last!.say('places', { zoneId: 13, held: 6, sold: 0 })

    expect(await screen.findByText('Quedan 344 de 350')).toBeInTheDocument()
  })

  it('without the live connection, reserving still works: the API has the last word (case 86)', async () => {
    vi.stubGlobal('EventSource', FakeStream)
    session(buyer)
    anEvent()
    recommendations()
    let sent: unknown
    server.use(http.post('*/api/events/1/reservations', async ({ request }) => {
      sent = await request.json()
      return HttpResponse.json(heldReservation, { status: 201 })
    }))

    const { user } = renderApp('/eventos/1/plazas?cantidad=2')
    await user.click(await screen.findByRole('button', { name: /^Pista,.*libres/ }))
    act(() => FakeStream.last!.onerror?.())
    expect(await screen.findByText(/el mapa no se actualiza en directo/)).toBeInTheDocument()
    await user.click(screen.getByRole('button', { name: 'Reservar 2 entradas' }))

    await waitFor(() => expect(sent).toEqual({ zoneId: 13, quantity: 2 }))
  })
})

describe('The seats of a zone', () => {
  it('when they cannot be loaded, says so and lets you try again (case 90)', async () => {
    session(buyer)
    anEvent()
    recommendations()
    let down = true
    server.use(http.get('*/api/events/1/zones/11/seats', () => (down ? problem(503, 'RESERVATIONS_UNAVAILABLE') : HttpResponse.json([seat(612, 'F', 12)]))))

    const { user } = renderApp('/eventos/1/plazas?cantidad=1')
    await user.click(await screen.findByRole('button', { name: /^Platea,.*libres/ }))
    const failure = await screen.findByRole('alert')
    down = false
    await user.click(within(failure).getByRole('button', { name: 'Reintentar' }))

    expect(await screen.findByRole('button', { name: 'Platea, fila F, asiento 12, libre' })).toBeInTheDocument()
  })

  it('the aisle is where the block of the row changes, not always in the middle (case 84)', async () => {
    session(buyer)
    anEvent()
    recommendations()
    server.use(http.get('*/api/events/1/zones/11/seats', () => HttpResponse.json([
      ...[1, 2, 3, 4].map((n) => seat(600 + n, 'A', n, 'FREE', { block: n <= 1 ? 1 : 2 })),
      ...[1, 2, 3, 4].map((n) => seat(610 + n, 'B', n)),
    ])))

    const { user } = renderApp('/eventos/1/plazas?cantidad=1')
    await user.click(await screen.findByRole('button', { name: /^Platea,.*libres/ }))
    await screen.findByRole('button', { name: 'Platea, fila A, asiento 1, libre' })

    const afterAisle = screen.getAllByRole('button', { name: /^Platea, fila/ })
      .filter((b) => b.classList.contains('seat--after-aisle')).map((b) => b.getAttribute('aria-label'))
    expect(afterAisle).toEqual(['Platea, fila A, asiento 2, libre'])
  })
})

describe('Paying', () => {
  it('keeps waiting for the payment after the connection fails once', async () => {
    session(buyer)
    anEvent()
    let call = 0
    server.use(http.get('*/api/orders/o-1', () => {
      call += 1
      if (call === 2) return HttpResponse.error()
      return HttpResponse.json({ ...order, status: call === 1 ? 'PENDING' : 'PAID', attempt: 1 })
    }))

    renderApp('/pedidos/o-1')

    expect(await screen.findByRole('heading', { name: '¡Entradas listas!' }, { timeout: 5000 })).toBeInTheDocument()
  })

  it('a first decline after an earlier attempt that expired goes back to the reservation, which is still alive', async () => {
    session(buyer)
    anEvent()
    server.use(
      http.get('*/api/orders/o-1', () => HttpResponse.json({ ...order, status: 'FAILED', attempt: 2 })),
      http.get('*/api/reservations/r-1', () => HttpResponse.json(heldReservation)),
    )

    const { router } = renderApp('/pedidos/o-1')

    await waitFor(() => expect(router.state.location.pathname).toBe('/reservas/r-1'))
    expect(await screen.findByText('El banco ha rechazado el pago')).toBeInTheDocument()
  })

  it('a reservation being paid says so, and comes back when it can be paid again', async () => {
    session(buyer)
    anEvent()
    let paying = true
    server.use(http.get('*/api/reservations/r-1', () =>
      HttpResponse.json(paying ? { ...heldReservation, status: 'PAYING', expiresAt: null } : heldReservation)))

    renderApp('/reservas/r-1')

    expect(await screen.findByText('Procesando tu pago…')).toBeInTheDocument()
    expect(screen.queryByText(/NaN/)).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: /^Pagar/ })).not.toBeInTheDocument()
    paying = false
    expect(await screen.findByRole('button', { name: /^Pagar/ }, { timeout: 4000 })).toBeInTheDocument()
  })
})

describe('With a reservation in the event', () => {
  it('the seats cannot be entered by their address', async () => {
    session(buyer)
    anEvent({}, {}, { held: 2 })
    recommendations()

    const { router } = renderApp('/eventos/1/plazas?cantidad=2')

    await waitFor(() => expect(router.state.location.pathname).toBe('/eventos/1'))
  })
})

describe('Finding the way', () => {
  it('an organizer without permission is sent to their events, not to a catalogue they cannot use', async () => {
    session(organizerAccount)

    renderApp('/eventos/1')

    expect(await screen.findByRole('link', { name: 'Ir a mi inicio' })).toHaveAttribute('href', '/organizador')
  })

  it('someone already signed in does not see the access form', async () => {
    session(buyer)
    server.use(http.get('*/api/tickets', () => HttpResponse.json([])))

    const { router } = renderApp('/acceso?volver=%2Fentradas')

    await waitFor(() => expect(router.state.location.pathname).toBe('/entradas'))
  })

  it('a connection failure in the preferences is not told as an event that does not exist', async () => {
    session(buyer)
    anEvent()
    server.use(http.get('*/api/events/1', () => HttpResponse.error()))

    renderApp('/eventos/1/preferencias')

    expect(await screen.findByText(/conexión/i)).toBeInTheDocument()
    expect(screen.queryByText('Este evento no existe o ya no está a la venta.')).not.toBeInTheDocument()
  })
})
