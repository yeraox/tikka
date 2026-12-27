import { screen } from '@testing-library/react'
import { describe, expect, it } from 'vitest'
import { anEvent, buyer, session } from '../../test/fixtures'
import { renderApp } from '../../test/render'

describe('What the buyer already has (case 13)', () => {
  it('with all the tickets of the limit, the event says so instead of offering to buy', async () => {
    session(buyer)
    anEvent({}, {}, { bought: 4 })

    renderApp('/eventos/1')

    expect(await screen.findByText('Ya tienes tus 4 entradas')).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Ver mis entradas' })).toHaveAttribute('href', '/entradas')
    expect(screen.queryByRole('link', { name: 'Comprar entradas' })).not.toBeInTheDocument()
  })

  it('with some bought, only the remaining ones can be chosen', async () => {
    session(buyer)
    anEvent({}, {}, { bought: 3 })

    renderApp('/eventos/1/preferencias')

    expect(await screen.findByText('Te queda 1 entrada de las 4 por persona.')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Una entrada más' })).toBeDisabled()
  })
})
