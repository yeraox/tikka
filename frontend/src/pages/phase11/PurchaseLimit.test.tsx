import { screen, waitFor } from '@testing-library/react'
import { http, HttpResponse } from 'msw'
import { describe, expect, it } from 'vitest'
import { anEvent, buyer, session } from '../../test/fixtures'
import { renderApp } from '../../test/render'
import { server } from '../../test/server'

describe('One purchase per account and event', () => {
  it('with a single ticket bought, the event says so instead of offering to buy (case 64)', async () => {
    session(buyer)
    anEvent({}, {}, { bought: 1 })

    renderApp('/eventos/1')

    expect(await screen.findByText('Ya has comprado en este evento')).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Ver mis entradas' })).toHaveAttribute('href', '/entradas')
    expect(screen.queryByRole('link', { name: 'Comprar entradas' })).not.toBeInTheDocument()
  })

  it.each(['preferencias', 'plazas'])('the address of %s goes back to the event (case 65)', async (page) => {
    session(buyer)
    anEvent({}, {}, { bought: 1 })
    server.use(http.get('*/api/events/1/recommendations', () => HttpResponse.json([])))

    const { router } = renderApp(`/eventos/1/${page}`)

    await waitFor(() => expect(router.state.location.pathname).toBe('/eventos/1'))
    expect(await screen.findByText('Ya has comprado en este evento')).toBeInTheDocument()
  })
})
