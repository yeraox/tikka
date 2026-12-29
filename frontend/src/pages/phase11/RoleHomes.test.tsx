import { screen, waitFor } from '@testing-library/react'
import { describe, expect, it } from 'vitest'
import { adminAccount, anEvent, buyer, card, catalogList, organizerAccount, session } from '../../test/fixtures'
import { renderApp } from '../../test/render'
import { server } from '../../test/server'
import { http, HttpResponse } from 'msw'

describe('Home for each role (case 11)', () => {
  it('a buyer starts at the home page', async () => {
    session(buyer)
    catalogList([card()])

    renderApp('/')

    expect(await screen.findByRole('heading', { level: 1, name: 'Entradas para lo que viene' })).toBeInTheDocument()
  })

  it('an organizer starts at their events and sees neither the catalogue nor buying', async () => {
    session(organizerAccount)
    server.use(http.get('*/api/organizer/events', () => HttpResponse.json([])))

    const { router } = renderApp('/')

    await waitFor(() => expect(router.state.location.pathname).toBe('/organizador'))
    expect(screen.queryByRole('link', { name: 'Eventos' })).not.toBeInTheDocument()
  })

  it('an administrator starts at the review queue', async () => {
    session(adminAccount)
    server.use(http.get('*/api/admin/events', () => HttpResponse.json([])))

    const { router } = renderApp('/')

    await waitFor(() => expect(router.state.location.pathname).toBe('/admin'))
  })

  it('an organizer cannot open the buying steps', async () => {
    session(organizerAccount)
    anEvent()

    renderApp('/eventos/1/preferencias')

    expect(await screen.findByRole('heading', { name: 'No tienes permiso para ver esto' })).toBeInTheDocument()
  })

  it('an administrator cannot open the buying steps either', async () => {
    session(adminAccount)
    anEvent()

    renderApp('/eventos/1/plazas')

    expect(await screen.findByRole('heading', { name: 'No tienes permiso para ver esto' })).toBeInTheDocument()
  })
})
