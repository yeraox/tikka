import { screen } from '@testing-library/react'
import { http, HttpResponse } from 'msw'
import { describe, expect, it } from 'vitest'
import { buyer, problem, session } from '../test/fixtures'
import { renderApp } from '../test/render'
import { server } from '../test/server'

describe('Access (case 8)', () => {
  it('tells you when the email or the password are wrong', async () => {
    session(null)
    server.use(http.post('*/api/auth/login', () => problem(401, 'INVALID_CREDENTIALS')))

    const { user } = renderApp('/acceso')
    await user.type(await screen.findByLabelText('Correo electrónico'), 'buyer@tikka.test')
    await user.type(screen.getByLabelText('Contraseña'), 'wrong-password')
    await user.click(screen.getByRole('button', { name: 'Entrar' }))

    expect(await screen.findByText('El correo o la contraseña no coinciden.')).toBeInTheDocument()
  })

  it('after signing in goes back to the page you came from', async () => {
    session(null)
    server.use(http.post('*/api/auth/login', () => HttpResponse.json(buyer)))

    const { user, router } = renderApp('/acceso?volver=%2Fentradas')
    await user.type(await screen.findByLabelText('Correo electrónico'), 'buyer@tikka.test')
    await user.type(screen.getByLabelText('Contraseña'), 'demo-password')
    await user.click(screen.getByRole('button', { name: 'Entrar' }))

    await screen.findByRole('heading', { name: 'Mis entradas' }).catch(() => undefined)
    expect(router.state.location.pathname).toBe('/entradas')
  })

  it('a demo account fills in the form', async () => {
    session(null)

    const { user } = renderApp('/acceso')
    await user.click(await screen.findByRole('button', { name: 'buyer@tikka.test' }))

    expect(screen.getByLabelText('Correo electrónico')).toHaveValue('buyer@tikka.test')
    expect(screen.getByLabelText('Contraseña')).toHaveValue('demo-password')
  })
})
