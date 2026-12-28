import { screen, waitFor } from '@testing-library/react'
import { http, HttpResponse } from 'msw'
import { describe, expect, it } from 'vitest'
import { anEvent, buyer, problem, session } from '../test/fixtures'
import { renderApp } from '../test/render'
import { server } from '../test/server'

const base = { id: 'o-1', reservationId: 'r-1', eventId: 1, zoneId: 11, quantity: 2, amount: '116.00', cardLast4: '4242', tickets: [] }

function orderAnswers(...answers: Record<string, unknown>[]) {
  let call = 0
  server.use(http.get('*/api/orders/o-1', () => HttpResponse.json({ ...base, ...answers[Math.min(call++, answers.length - 1)] })))
}

describe('Payment in progress (case 13)', () => {
  it('waits while the payment is pending and then shows the tickets are ready', async () => {
    session(buyer)
    anEvent()
    orderAnswers({ status: 'PENDING', attempt: 1 }, { status: 'PAID', attempt: 1 })

    renderApp('/pedidos/o-1')

    expect(await screen.findByText('Procesando tu pago…')).toBeInTheDocument()
    expect(await screen.findByRole('heading', { name: '¡Entradas listas!' }, { timeout: 4000 })).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Ver mis entradas' })).toHaveAttribute('href', '/entradas')
  })

  it('after a first decline goes back to the reservation and says why', async () => {
    session(buyer)
    anEvent()
    orderAnswers({ status: 'FAILED', attempt: 1 })
    server.use(
      http.get('*/api/reservations/r-1', () => HttpResponse.json({ id: 'r-1', eventId: 1, zoneId: 11, seatIds: [], quantity: 2, expiresAt: new Date(Date.now() + 300_000).toISOString(), extended: false, status: 'HELD' })),
    )

    const { router } = renderApp('/pedidos/o-1')

    await waitFor(() => expect(router.state.location.pathname).toBe('/reservas/r-1'))
    expect(await screen.findByText('El banco ha rechazado el pago')).toBeInTheDocument()
  })

  it('after a second decline says the seats were released', async () => {
    session(buyer)
    anEvent()
    orderAnswers({ status: 'FAILED', attempt: 2 })
    server.use(http.get('*/api/reservations/r-1', () => problem(404, 'RESERVATION_NOT_FOUND')))

    renderApp('/pedidos/o-1')

    expect(await screen.findByRole('heading', { name: 'Hemos liberado tus asientos' })).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Elegir otros asientos' })).toHaveAttribute('href', '/eventos/1/plazas')
  })
})
