import { screen, waitFor } from '@testing-library/react'
import { http, HttpResponse } from 'msw'
import { describe, expect, it } from 'vitest'
import { anEvent, at, buyer, card, catalogList, session } from '../../test/fixtures'
import { renderApp } from '../../test/render'
import { server } from '../../test/server'

describe('Back buttons (case 17)', () => {
  it('the event page goes back to the catalogue', async () => {
    session(buyer)
    anEvent()
    catalogList([card()])

    const { user, router } = renderApp('/eventos/1')
    await user.click(await screen.findByRole('link', { name: 'Volver' }))

    expect(router.state.location.pathname).toBe('/eventos')
  })

  it('the preferences go back to the event', async () => {
    session(buyer)
    anEvent()

    const { user, router } = renderApp('/eventos/1/preferencias')
    await user.click(await screen.findByRole('link', { name: 'Volver' }))

    expect(router.state.location.pathname).toBe('/eventos/1')
  })

  it('the ticket detail goes back to my tickets', async () => {
    session(buyer)
    server.use(http.get('*/api/tickets', () => HttpResponse.json([{ code: 'TKK-A1', orderId: 'o-1', eventId: 1,
      eventName: 'Noches de Cámara', startsAt: '2027-02-13T20:00:00Z', zoneName: 'Platea', row: 'F', number: 12 }])))

    const { user, router } = renderApp('/entradas/TKK-A1')
    await user.click(await screen.findByRole('link', { name: 'Volver' }))

    expect(router.state.location.pathname).toBe('/entradas')
  })
})

describe('Time to buy (case 18)', () => {
  it('the purchase session countdown shows from the first step', async () => {
    session(buyer)
    anEvent()

    renderApp('/eventos/1/preferencias')

    expect(await screen.findByRole('timer', { name: 'Tiempo para comprar' })).toHaveTextContent(/0?9:\d\d/)
  })

  it('also on the seat map', async () => {
    session(buyer)
    anEvent()
    server.use(http.get('*/api/events/1/recommendations', () => HttpResponse.json([])))

    renderApp('/eventos/1/plazas?cantidad=2')

    expect(await screen.findByRole('timer', { name: 'Tiempo para comprar' })).toHaveTextContent(/0?9:\d\d/)
  })

  it('when the time is up, says so and goes back to the event', async () => {
    session(buyer)
    anEvent()
    server.use(http.post('*/api/events/1/checkout', () => HttpResponse.json({ eventId: 1, expiresAt: at(0.02), extended: false })))

    const { router } = renderApp('/eventos/1/preferencias')

    await waitFor(() => expect(router.state.location.pathname).toBe('/eventos/1'), { timeout: 5000 })
    expect(await screen.findByText('Se acabó tu tiempo para comprar')).toBeInTheDocument()
  })
})
