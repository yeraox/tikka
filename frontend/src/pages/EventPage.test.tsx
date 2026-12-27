import { screen, within } from '@testing-library/react'
import { describe, expect, it } from 'vitest'
import { anEvent, at, buyer, session } from '../test/fixtures'
import { renderApp } from '../test/render'

describe('Event page (case 7)', () => {
  it('before the sale opens shows the countdown and does not let you buy', async () => {
    session(null)
    anEvent({ saleOpensAt: at(134.5) })

    renderApp('/eventos/1')

    expect(await screen.findByRole('heading', { level: 1, name: 'Noches de Cámara' })).toBeInTheDocument()
    const countdown = screen.getByRole('timer')
    expect(within(countdown).getByText('02')).toBeInTheDocument()
    expect(within(countdown).getByText('14')).toBeInTheDocument()
    expect(screen.queryByRole('link', { name: 'Comprar entradas' })).not.toBeInTheDocument()
    expect(screen.getByRole('button', { name: /Disponible el/ })).toBeDisabled()
  })

  it('shows each zone with its final price', async () => {
    session(null)
    anEvent()

    renderApp('/eventos/1')

    const zones = await screen.findByRole('list', { name: 'Zonas y precios' })
    expect(within(zones).getByText('Platea')).toBeInTheDocument()
    expect(within(zones).getByText('58,00 €')).toBeInTheDocument()
    expect(screen.getByText(/Desde 28,00/)).toBeInTheDocument()
  })

  it('with the sale open and no session, buying goes to sign in and remembers where to come back', async () => {
    session(null)
    anEvent()

    const { user, router } = renderApp('/eventos/1')
    await user.click(await screen.findByRole('link', { name: 'Comprar entradas' }))

    expect(router.state.location.pathname).toBe('/acceso')
    expect(new URLSearchParams(router.state.location.search).get('volver')).toBe('/eventos/1/preferencias')
  })

  it('with the sale open and a session, buying goes to the preferences', async () => {
    session(buyer)
    anEvent()

    const { user, router } = renderApp('/eventos/1')
    await user.click(await screen.findByRole('link', { name: 'Comprar entradas' }))

    expect(router.state.location.pathname).toBe('/eventos/1/preferencias')
  })
})
