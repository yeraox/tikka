import { fireEvent, screen, waitFor, within } from '@testing-library/react'
import { http, HttpResponse } from 'msw'
import { describe, expect, it } from 'vitest'
import { at, organizerAccount, session } from '../../test/fixtures'
import { renderApp } from '../../test/render'
import { server } from '../../test/server'

const managed = (overrides: Record<string, unknown> = {}) => ({
  id: 7, name: 'Noches de Cámara', venueId: 5, venueName: 'Teatro Alameda', status: 'DRAFT', startsAt: at(60 * 24 * 30),
  saleOpensAt: at(60 * 24 * 20), purchaseLimit: 4, rejectionReason: null, category: 'MUSIC',
  zones: [{ zoneId: 11, zoneName: 'Platea', type: 'SEATED', price: '58.00', capacity: null }], ...overrides,
})

const venues = [{ id: 5, name: 'Teatro Alameda', zones: [{ id: 11, name: 'Platea', type: 'SEATED' }, { id: 13, name: 'Pista', type: 'GENERAL' }] }]

describe('Organizer (case 16)', () => {
  it('lists my events with their status and the rejection reason', async () => {
    session(organizerAccount)
    server.use(http.get('*/api/organizer/events', () => HttpResponse.json([
      managed(),
      managed({ id: 8, name: 'Final Liga de Pádel', status: 'REJECTED', rejectionReason: 'La apertura coincide con otro evento.' }),
      managed({ id: 9, name: 'Gala de Danza', status: 'IN_REVIEW' }),
    ])))

    renderApp('/organizador')

    const table = await screen.findByRole('table')
    expect(within(table).getByRole('row', { name: /Noches de Cámara.*Borrador/ })).toBeInTheDocument()
    expect(within(table).getByRole('row', { name: /Gala de Danza.*En revisión/ })).toBeInTheDocument()
    expect(within(table).getByText('Motivo: La apertura coincide con otro evento.')).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Crear evento' })).toHaveAttribute('href', '/organizador/eventos/nuevo')
  })

  it('the form says what is missing before sending anything', async () => {
    session(organizerAccount)
    server.use(http.get('*/api/organizer/venues', () => HttpResponse.json(venues)))
    let posted = false
    server.use(http.post('*/api/organizer/events', () => { posted = true; return HttpResponse.json(managed(), { status: 201 }) }))

    const { user } = renderApp('/organizador/eventos/nuevo')
    await user.click(await screen.findByRole('button', { name: 'Guardar borrador' }))

    expect(await screen.findAllByText('Este campo es obligatorio.')).not.toHaveLength(0)
    expect(posted).toBe(false)
  })

  it('creates a draft with venue, dates, category and zone prices', async () => {
    session(organizerAccount)
    server.use(http.get('*/api/organizer/venues', () => HttpResponse.json(venues)))
    server.use(http.get('*/api/organizer/events/7', () => HttpResponse.json(managed())))
    let body: unknown
    server.use(http.post('*/api/organizer/events', async ({ request }) => {
      body = await request.json()
      return HttpResponse.json(managed(), { status: 201 })
    }))

    const { user, router } = renderApp('/organizador/eventos/nuevo')
    await user.type(await screen.findByLabelText('Nombre'), 'Noches de Cámara')
    await user.selectOptions(screen.getByLabelText('Recinto'), '5')
    await user.selectOptions(screen.getByLabelText('Categoría'), 'MUSIC')
    fireEvent.change(screen.getByLabelText('Fecha y hora'), { target: { value: '2027-03-01T20:00' } })
    fireEvent.change(screen.getByLabelText('Apertura de venta'), { target: { value: '2027-02-01T12:00' } })
    await user.click(await screen.findByRole('checkbox', { name: 'Platea' }))
    await user.type(screen.getByLabelText('Precio de Platea (€)'), '58')
    await user.click(screen.getByRole('button', { name: 'Guardar borrador' }))

    await waitFor(() => expect(router.state.location.pathname).toBe('/organizador/eventos/7'))
    expect(body).toEqual({
      venueId: 5, name: 'Noches de Cámara', category: 'MUSIC', purchaseLimit: 4,
      startsAt: new Date('2027-03-01T20:00').toISOString(), saleOpensAt: new Date('2027-02-01T12:00').toISOString(),
      zones: [{ zoneId: 11, price: '58.00', capacity: null }],
    })
  })

  it('with the sale open, prices are locked and it says why', async () => {
    session(organizerAccount)
    server.use(http.get('*/api/organizer/venues', () => HttpResponse.json(venues)))
    server.use(http.get('*/api/organizer/events/7', () => HttpResponse.json(managed({ status: 'APPROVED', saleOpensAt: at(-60) }))))

    renderApp('/organizador/eventos/7')

    expect(await screen.findByText('Con la venta abierta solo puedes cambiar el nombre y la fecha.')).toBeInTheDocument()
    expect(screen.getByLabelText('Precio de Platea (€)')).toBeDisabled()
    expect(screen.getByLabelText('Nombre')).toBeEnabled()
  })

  it('a draft can be sent to review', async () => {
    session(organizerAccount)
    server.use(http.get('*/api/organizer/venues', () => HttpResponse.json(venues)))
    server.use(http.get('*/api/organizer/events/7', () => HttpResponse.json(managed())))
    server.use(http.put('*/api/organizer/events/7', () => HttpResponse.json(managed())))
    let submitted = false
    server.use(http.post('*/api/organizer/events/7/submit', () => { submitted = true; return HttpResponse.json(managed({ status: 'IN_REVIEW' })) }))

    const { user } = renderApp('/organizador/eventos/7')
    await user.click(await screen.findByRole('button', { name: 'Enviar a revisión' }))

    expect(await screen.findByText('Enviado a revisión.')).toBeInTheDocument()
    expect(submitted).toBe(true)
  })
})
