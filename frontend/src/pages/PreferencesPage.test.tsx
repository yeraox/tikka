import { fireEvent, screen, within } from '@testing-library/react'
import { describe, expect, it } from 'vitest'
import { anEvent, buyer, session } from '../test/fixtures'
import { renderApp } from '../test/render'

describe('Preferences (case 10)', () => {
  it('does not let the quantity go over the purchase limit', async () => {
    session(buyer)
    anEvent({ purchaseLimit: 3 })

    const { user } = renderApp('/eventos/1/preferencias')
    const more = await screen.findByRole('button', { name: 'Una entrada más' })
    await user.click(more)
    await user.click(more)

    expect(screen.getByRole('spinbutton', { name: 'Número de entradas' })).toHaveValue(3)
    expect(more).toBeDisabled()
    expect(screen.getByText('Has llegado al máximo de 3 entradas.')).toBeInTheDocument()
  })

  it('lists which zones fit the budget per ticket', async () => {
    session(buyer)
    anEvent()

    renderApp('/eventos/1/preferencias')
    fireEvent.change(await screen.findByRole('slider', { name: 'Presupuesto por entrada' }), { target: { value: '45' } })

    const fits = screen.getByRole('list', { name: 'Zonas y precios' })
    expect(within(fits).getByText(/Platea/).closest('li')).toHaveTextContent('por encima')
    expect(within(fits).getByText(/Anfiteatro/).closest('li')).toHaveTextContent('encaja')
  })

  it('warns when no zone fits the budget', async () => {
    session(buyer)
    anEvent()

    renderApp('/eventos/1/preferencias')
    fireEvent.change(await screen.findByRole('slider', { name: 'Presupuesto por entrada' }), { target: { value: '20' } })

    expect(screen.getByText('Ninguna zona cabe en ese presupuesto. Súbelo un poco para ver opciones.')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Ver asientos' })).toBeDisabled()
  })

  it('carries the choices to the seat map', async () => {
    session(buyer)
    anEvent()

    const { user, router } = renderApp('/eventos/1/preferencias')
    await user.click(await screen.findByRole('button', { name: 'Una entrada más' }))
    await user.click(screen.getByRole('checkbox', { name: 'Necesito asientos accesibles' }))
    await user.click(screen.getByRole('button', { name: 'Ver asientos' }))

    expect(router.state.location.pathname).toBe('/eventos/1/plazas')
    const params = new URLSearchParams(router.state.location.search)
    expect(params.get('cantidad')).toBe('3')
    expect(params.get('accesible')).toBe('1')
  })
})
