import { screen } from '@testing-library/react'
import { describe, expect, it } from 'vitest'
import { buyer, session } from '../test/fixtures'
import { renderApp } from '../test/render'

describe('Protected routes (case 9)', () => {
  it('without a session sends you to sign in with the way back', async () => {
    session(null)

    const { router } = renderApp('/entradas')

    await screen.findByRole('heading', { name: 'Entra en tu cuenta' })
    expect(router.state.location.pathname).toBe('/acceso')
    expect(new URLSearchParams(router.state.location.search).get('volver')).toBe('/entradas')
  })

  it('with a role that is not allowed shows the 403 page', async () => {
    session(buyer)

    renderApp('/admin')

    expect(await screen.findByRole('heading', { name: 'No tienes permiso para ver esto' })).toBeInTheDocument()
  })

  it('an unknown URL shows the 404 page', async () => {
    session(null)

    renderApp('/no-existe')

    expect(await screen.findByRole('heading', { name: 'No encontramos esta página' })).toBeInTheDocument()
  })
})
