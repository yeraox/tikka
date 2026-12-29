import { screen, waitFor, within } from '@testing-library/react'
import { http, HttpResponse } from 'msw'
import { describe, expect, it } from 'vitest'
import { anEvent, at, buyer, card, catalogList, session } from '../../test/fixtures'
import { renderApp } from '../../test/render'
import { server } from '../../test/server'

const held = { id: 'r-1', eventId: 1, zoneId: 13, seatIds: [], quantity: 2, expiresAt: at(8), extended: false, status: 'HELD' }
const myReservations = (...list: unknown[]) => server.use(http.get('*/api/reservations', () => HttpResponse.json(list)))

describe('There is no "My reservations" (case 73)', () => {
  it('the menu of a buyer offers events and tickets only', async () => {
    session(buyer)
    catalogList([card()])

    renderApp('/')

    await screen.findByRole('link', { name: /Noches de Cámara/ })
    expect(screen.queryByRole('link', { name: 'Mis reservas' })).not.toBeInTheDocument()
    expect(screen.getAllByRole('link', { name: 'Mis entradas' }).length).toBeGreaterThan(0)
  })

  it('its old address goes to the start', async () => {
    session(buyer)
    catalogList([card()])

    const { router } = renderApp('/reservas')

    await waitFor(() => expect(router.state.location.pathname).toBe('/'))
  })
})

describe('An unfinished purchase leads straight to itself (case 74)', () => {
  it('from the event', async () => {
    session(buyer)
    anEvent({}, {}, { held: 2 })
    myReservations(held)

    renderApp('/eventos/1')

    const main = await screen.findByRole('main')
    expect(await within(main).findByRole('link', { name: 'Termina tu compra' })).toHaveAttribute('href', '/reservas/r-1')
    expect(screen.queryByRole('link', { name: 'Comprar entradas' })).not.toBeInTheDocument()
  })

  it('from any other page, with the band', async () => {
    session(buyer)
    catalogList([card()])
    myReservations(held)

    renderApp('/')

    expect(await screen.findByRole('link', { name: /Continuar/ })).toHaveAttribute('href', '/reservas/r-1')
  })

  it('while it is being paid, the band and the event lead to the payment, with no deadline', async () => {
    session(buyer)
    anEvent({}, {}, { bought: 2 })
    myReservations({ ...held, status: 'PAYING', expiresAt: null })

    renderApp('/eventos/1')

    const main = await screen.findByRole('main')
    expect(await within(main).findByRole('link', { name: 'Ver el pago' })).toHaveAttribute('href', '/reservas/r-1')
    expect(await screen.findByRole('link', { name: /Procesando tu pago/ })).toHaveAttribute('href', '/reservas/r-1')
    expect(screen.queryByText(/NaN/)).not.toBeInTheDocument()
    expect(screen.queryByText('Ya has comprado en este evento')).not.toBeInTheDocument()
  })
})
