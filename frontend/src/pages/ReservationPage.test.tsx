import { screen, waitFor } from '@testing-library/react'
import { http, HttpResponse } from 'msw'
import { describe, expect, it } from 'vitest'
import { anEvent, at, buyer, seat, session } from '../test/fixtures'
import { renderApp } from '../test/render'
import { server } from '../test/server'

function aReservation(overrides: Record<string, unknown> = {}) {
  const reservation = { id: 'r-1', eventId: 1, zoneId: 11, seatIds: [612, 613], quantity: 2, expiresAt: at(7.7), extended: false, status: 'HELD', ...overrides }
  server.use(
    http.get('*/api/reservations/r-1', () => HttpResponse.json(reservation)),
    http.get('*/api/events/1/zones/11/seats', () => HttpResponse.json([seat(612, 'F', 12, 'HELD'), seat(613, 'F', 13, 'HELD')])),
  )
  return reservation
}

describe('Reservation (case 12)', () => {
  it('shows the time left, the seats and the final total', async () => {
    session(buyer)
    anEvent()
    aReservation()

    renderApp('/reservas/r-1')

    expect(await screen.findByText(/Te quedan 0[67]:\d\d/)).toBeInTheDocument()
    expect(screen.getByText('Platea · fila F · asientos 12–13')).toBeInTheDocument()
    expect(screen.getByText('Total 116,00 € · precio final')).toBeInTheDocument()
  })

  it('warns when two minutes or less are left', async () => {
    session(buyer)
    anEvent()
    aReservation({ expiresAt: at(1.5) })

    renderApp('/reservas/r-1')

    expect(await screen.findByText('Te queda menos de 2 minutos')).toBeInTheDocument()
  })

  it('can be extended only once', async () => {
    session(buyer)
    anEvent()
    aReservation()
    server.use(http.post('*/api/reservations/r-1/extend', () =>
      HttpResponse.json({ id: 'r-1', eventId: 1, zoneId: 11, seatIds: [612, 613], quantity: 2, expiresAt: at(12.7), extended: true, status: 'HELD' })))

    const { user } = renderApp('/reservas/r-1')
    await user.click(await screen.findByRole('button', { name: /Ampliar 5 min/ }))

    expect(await screen.findByText('Ampliada 5 min')).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: /Ampliar 5 min/ })).not.toBeInTheDocument()
  })

  it('releases the seats only after confirming', async () => {
    session(buyer)
    anEvent()
    aReservation()
    let released = false
    server.use(http.delete('*/api/reservations/r-1', () => {
      released = true
      return new HttpResponse(null, { status: 204 })
    }))

    const { user, router } = renderApp('/reservas/r-1')
    await user.click(await screen.findByRole('button', { name: 'Soltar los asientos' }))
    expect(await screen.findByRole('dialog', { name: '¿Soltar los asientos?' })).toBeInTheDocument()
    expect(released).toBe(false)
    await user.click(screen.getByRole('button', { name: 'Sí, soltar' }))

    await waitFor(() => expect(released).toBe(true))
    await waitFor(() => expect(router.state.location.pathname).toBe('/eventos/1/plazas'))
  })

  it('paying sends the card and goes to the payment in progress', async () => {
    session(buyer)
    anEvent()
    aReservation()
    let card: unknown
    server.use(http.post('*/api/reservations/r-1/orders', async ({ request }) => {
      card = await request.json()
      return HttpResponse.json({ id: 'o-1', status: 'PENDING', reservationId: 'r-1', eventId: 1, zoneId: 11, quantity: 2, amount: '116.00', attempt: 1, cardLast4: '4242', tickets: [] }, { status: 202 })
    }))

    const { user, router } = renderApp('/reservas/r-1')
    await user.type(await screen.findByLabelText('Número de tarjeta'), '4242424242424242')
    await user.click(screen.getByRole('button', { name: /Pagar 116,00/ }))

    await waitFor(() => expect(router.state.location.pathname).toBe('/pedidos/o-1'))
    expect(card).toEqual({ cardNumber: '4242424242424242' })
  })
})
