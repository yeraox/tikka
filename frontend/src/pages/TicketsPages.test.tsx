import { screen, waitFor, within } from '@testing-library/react'
import { http, HttpResponse } from 'msw'
import { describe, expect, it } from 'vitest'
import { anEvent, at, buyer, session } from '../test/fixtures'
import { renderApp } from '../test/render'
import { server } from '../test/server'

const ticket = (code: string, eventId: number, eventName: string, row: string | null, number: number | null, zoneName = 'Platea') =>
  ({ code, orderId: 'o-1', eventId, eventName, startsAt: '2027-02-13T20:00:00Z', zoneName, row, number })

describe('My reservations, my tickets and ticket detail (case 14)', () => {
  it('lists the active reservations, each with its way back', async () => {
    session(buyer)
    anEvent()
    anEvent({ id: 2, name: 'Gala de Danza' })
    server.use(http.get('*/api/reservations', () => HttpResponse.json([
      { id: 'r-1', eventId: 1, zoneId: 13, seatIds: [], quantity: 2, expiresAt: at(7), extended: false, status: 'HELD' },
      { id: 'r-2', eventId: 2, zoneId: 13, seatIds: [], quantity: 1, expiresAt: at(3), extended: false, status: 'HELD' },
    ])))

    renderApp('/reservas')

    const first = await screen.findByRole('article', { name: /Noches de Cámara/ })
    expect(within(first).getByRole('link', { name: 'Continuar' })).toHaveAttribute('href', '/reservas/r-1')
    expect(await screen.findByRole('article', { name: /Gala de Danza/ })).toBeInTheDocument()
  })

  it('says when there are no active reservations', async () => {
    session(buyer)

    renderApp('/reservas')

    expect(await screen.findByText('No tienes reservas activas.')).toBeInTheDocument()
  })

  it('with no tickets offers a way back to the catalogue', async () => {
    session(buyer)
    server.use(http.get('*/api/tickets', () => HttpResponse.json([])))

    renderApp('/entradas')

    expect(await screen.findByRole('heading', { name: 'Aún no tienes entradas' })).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Ver eventos' })).toHaveAttribute('href', '/')
  })

  it('groups the tickets by event and shows each code', async () => {
    session(buyer)
    server.use(http.get('*/api/tickets', () => HttpResponse.json([
      ticket('TKK-7QX4-M2', 1, 'Noches de Cámara', 'F', 12),
      ticket('TKK-7QX4-M3', 1, 'Noches de Cámara', 'F', 13),
      ticket('TKK-4RB7-P1', 3, 'Rock en el Pabellón', null, null, 'Pista'),
    ])))

    renderApp('/entradas')

    const chamber = await screen.findByRole('region', { name: /Noches de Cámara/ })
    expect(within(chamber).getByText('TKK-7QX4-M2')).toBeInTheDocument()
    expect(within(chamber).getByText('TKK-7QX4-M3')).toBeInTheDocument()
    const rock = screen.getByRole('region', { name: /Rock en el Pabellón/ })
    expect(within(rock).getByText('Pista · sin asiento asignado')).toBeInTheDocument()
  })

  it('the ticket detail shows the code as text and as a QR', async () => {
    session(buyer)
    server.use(http.get('*/api/tickets', () => HttpResponse.json([ticket('TKK-7QX4-M2', 1, 'Noches de Cámara', 'F', 12)])))

    renderApp('/entradas/TKK-7QX4-M2')

    expect(await screen.findByText('TKK-7QX4-M2')).toBeInTheDocument()
    expect(screen.getByText('Platea · fila F · asiento 12')).toBeInTheDocument()
    await waitFor(() => expect(screen.getByRole('img', { name: 'Código de la entrada TKK-7QX4-M2' }).querySelector('svg')).not.toBeNull())
  })
})
