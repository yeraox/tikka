import { screen, waitFor } from '@testing-library/react'
import { http, HttpResponse } from 'msw'
import { describe, expect, it } from 'vitest'
import { anEvent, at, buyer, problem, seat, session } from '../test/fixtures'
import { renderApp } from '../test/render'
import { server } from '../test/server'

const reservation = { id: 'r-1', eventId: 1, zoneId: 11, seatIds: [612, 613], quantity: 2, expiresAt: at(10), extended: false, status: 'HELD' }

function seatsOfPlatea(seats = [seat(611, 'F', 11, 'SOLD'), seat(612, 'F', 12), seat(613, 'F', 13), seat(614, 'F', 14, 'HELD')]) {
  server.use(http.get('*/api/events/1/zones/11/seats', () => HttpResponse.json(seats)))
}

function recommendations(list: unknown[] = []) {
  server.use(http.get('*/api/events/1/recommendations', () => HttpResponse.json(list)))
}

describe('Seat map and recommendations (case 11)', () => {
  it('reserves the recommendation', async () => {
    session(buyer)
    anEvent()
    seatsOfPlatea()
    recommendations([{ zoneId: 11, zoneName: 'Platea', quantity: 2, pricePerPlace: '58.00', total: '116.00', score: 1,
      seats: [{ id: 612, row: 'F', number: 12 }, { id: 613, row: 'F', number: 13 }] }])
    let sent: unknown
    server.use(http.post('*/api/events/1/reservations', async ({ request }) => {
      sent = await request.json()
      return HttpResponse.json(reservation, { status: 201 })
    }))

    const { user, router } = renderApp('/eventos/1/plazas?cantidad=2&presupuesto=60')
    expect(await screen.findByText('Platea · fila F · asientos 12–13')).toBeInTheDocument()
    await user.click(screen.getByRole('button', { name: 'Reservar 2 asientos' }))

    await waitFor(() => expect(router.state.location.pathname).toBe('/reservas/r-1'))
    expect(sent).toEqual({ zoneId: 11, seatIds: [612, 613], accessibilityDeclared: false })
  })

  it('lets you choose free seats on the map up to the quantity, never a taken one', async () => {
    session(buyer)
    anEvent()
    seatsOfPlatea()
    recommendations()
    let sent: unknown
    server.use(http.post('*/api/events/1/reservations', async ({ request }) => {
      sent = await request.json()
      return HttpResponse.json(reservation, { status: 201 })
    }))

    const { user } = renderApp('/eventos/1/plazas?cantidad=2')
    await user.click(await screen.findByRole('button', { name: /^Platea,.*libres/ }))
    const twelve = await screen.findByRole('button', { name: 'Platea, fila F, asiento 12, libre' })
    expect(screen.getByRole('button', { name: 'Platea, fila F, asiento 11, ocupado' })).toBeDisabled()
    expect(screen.getByRole('button', { name: 'Platea, fila F, asiento 14, ocupado' })).toBeDisabled()
    await user.click(twelve)
    await user.click(screen.getByRole('button', { name: 'Platea, fila F, asiento 13, libre' }))

    expect(screen.getByRole('button', { name: 'Platea, fila F, asiento 12, tu selección' })).toHaveAttribute('aria-pressed', 'true')
    await user.click(screen.getByRole('button', { name: 'Reservar 2 asientos' }))
    await waitFor(() => expect(sent).toEqual({ zoneId: 11, seatIds: [612, 613], accessibilityDeclared: false }))
  })

  it('every seat can be chosen with the keyboard', async () => {
    session(buyer)
    anEvent()
    seatsOfPlatea()
    recommendations()

    const { user } = renderApp('/eventos/1/plazas?cantidad=1')
    await user.click(await screen.findByRole('button', { name: /^Platea,.*libres/ }))
    const twelve = await screen.findByRole('button', { name: 'Platea, fila F, asiento 12, libre' })
    twelve.focus()
    await user.keyboard('{Enter}')

    expect(twelve).toHaveAttribute('aria-pressed', 'true')
  })

  it('when someone was faster, says so and refreshes the map', async () => {
    session(buyer)
    anEvent()
    let calls = 0
    server.use(http.get('*/api/events/1/zones/11/seats', () => {
      calls += 1
      return HttpResponse.json(calls === 1 ? [seat(612, 'F', 12), seat(613, 'F', 13)] : [seat(612, 'F', 12, 'HELD'), seat(613, 'F', 13)])
    }))
    recommendations()
    server.use(http.post('*/api/events/1/reservations', () => problem(409, 'SEATS_UNAVAILABLE')))

    const { user } = renderApp('/eventos/1/plazas?cantidad=1')
    await user.click(await screen.findByRole('button', { name: /^Platea,.*libres/ }))
    await user.click(await screen.findByRole('button', { name: 'Platea, fila F, asiento 12, libre' }))
    await user.click(screen.getByRole('button', { name: 'Reservar 1 asientos' }))

    expect(await screen.findByText('Alguien ha sido más rápido con algún asiento. Hemos actualizado el mapa.')).toBeInTheDocument()
    expect(await screen.findByRole('button', { name: 'Platea, fila F, asiento 12, ocupado' })).toBeDisabled()
  })

  it('in a general zone you choose how many places instead of seats', async () => {
    session(buyer)
    anEvent()
    recommendations()
    let sent: unknown
    server.use(http.post('*/api/events/1/reservations', async ({ request }) => {
      sent = await request.json()
      return HttpResponse.json({ ...reservation, zoneId: 13, seatIds: [], quantity: 3 }, { status: 201 })
    }))

    const { user } = renderApp('/eventos/1/plazas?cantidad=3')
    await user.click(await screen.findByRole('button', { name: /^Pista,.*libres/ }))
    await user.click(await screen.findByRole('button', { name: 'Reservar 3 entradas' }))

    await waitFor(() => expect(sent).toEqual({ zoneId: 13, quantity: 3 }))
  })
})
