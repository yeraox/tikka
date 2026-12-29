import { fireEvent, screen, waitFor, within } from '@testing-library/react'
import { http, HttpResponse } from 'msw'
import { describe, expect, it } from 'vitest'
import { at, organizerAccount, session } from '../../test/fixtures'
import { renderApp } from '../../test/render'
import { server } from '../../test/server'

const managed = (overrides: Record<string, unknown> = {}) => ({
  id: 7, name: 'Noches de Cámara', venueId: 5, venueName: 'Teatro Alameda', status: 'DRAFT', startsAt: at(60 * 24 * 30),
  saleOpensAt: at(60 * 24 * 20), saleClosesAt: at(60 * 24 * 20 + 120), sales: { sold: 0, capacity: 100, revenue: '0.00' }, purchaseLimit: 4, rejectionReason: null, category: 'MUSIC',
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
    fireEvent.change(screen.getByLabelText('Cierre de venta'), { target: { value: '2027-02-01T14:00' } })
    await user.click(await screen.findByRole('checkbox', { name: 'Platea' }))
    await user.type(screen.getByLabelText('Precio de Platea (€)'), '58')
    await user.click(screen.getByRole('button', { name: 'Guardar borrador' }))

    await waitFor(() => expect(router.state.location.pathname).toBe('/organizador/eventos/7'))
    expect(body).toEqual({
      venueId: 5, name: 'Noches de Cámara', category: 'MUSIC', purchaseLimit: 4,
      startsAt: new Date('2027-03-01T20:00').toISOString(), saleOpensAt: new Date('2027-02-01T12:00').toISOString(),
      saleClosesAt: new Date('2027-02-01T14:00').toISOString(),
      durationMinutes: 120, otherDates: [], cover: null,
      zones: [{ zoneId: 11, price: '58.00', capacity: null }],
    })
  })

  it('with the sale open nothing can be changed and it says why', async () => {
    session(organizerAccount)
    server.use(http.get('*/api/organizer/venues', () => HttpResponse.json(venues)))
    server.use(http.get('*/api/organizer/events/7', () => HttpResponse.json(managed({ status: 'APPROVED', saleOpensAt: at(-60) }))))

    renderApp('/organizador/eventos/7')

    expect(await screen.findByText('Aprobado: lo que se aprobó ya no se cambia.')).toBeInTheDocument()
    expect(screen.queryByLabelText('Precio de Platea (€)')).not.toBeInTheDocument()
    expect(screen.queryByLabelText('Nombre')).not.toBeInTheDocument()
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

  it('sets the price of all the sections of a stand at once', async () => {
    session(organizerAccount)
    server.use(http.get('*/api/organizer/venues', () => HttpResponse.json([{ id: 6, name: 'Estadio Municipal', zones: [101, 102, 103].map((n) => (
      { id: n, name: `Grada Baja ${n}`, type: 'SEATED' })) }])))
    server.use(http.get('*/api/organizer/events/7', () => HttpResponse.json(managed({ venueId: 6, zones: [] }))))
    let body: { zones: unknown[] } | undefined
    server.use(http.put('*/api/organizer/events/7', async ({ request }) => {
      body = await request.json() as typeof body
      return HttpResponse.json(managed({ venueId: 6 }))
    }))

    const { user } = renderApp('/organizador/eventos/7')
    await user.type(await screen.findByLabelText('Precio de todas las de Grada Baja (€)'), '30')
    await user.click(screen.getByText('Ver las 3 secciones'))
    await user.clear(screen.getByLabelText('Precio de Grada Baja 102 (€)'))
    await user.type(screen.getByLabelText('Precio de Grada Baja 102 (€)'), '45')
    await user.click(screen.getByRole('button', { name: 'Guardar borrador' }))

    await waitFor(() => expect(body?.zones).toEqual([
      { zoneId: 101, price: '30.00', capacity: null }, { zoneId: 102, price: '45.00', capacity: null }, { zoneId: 103, price: '30.00', capacity: null },
    ]))
  })

  it('says that the purchase limit goes from 1 to 10 instead of a generic error', async () => {
    session(organizerAccount)
    server.use(http.get('*/api/organizer/venues', () => HttpResponse.json(venues)))
    server.use(http.get('*/api/organizer/events/7', () => HttpResponse.json(managed())))

    const { user } = renderApp('/organizador/eventos/7')
    fireEvent.change(await screen.findByLabelText('Límite por persona'), { target: { value: '11' } })
    await user.click(screen.getByRole('button', { name: 'Guardar borrador' }))

    expect(await screen.findByText('Escribe un número entre 1 y 10.')).toBeInTheDocument()
  })

  it('a new event sent straight to review keeps its own address, so reloading does not lose it', async () => {
    session(organizerAccount)
    server.use(
      http.get('*/api/organizer/venues', () => HttpResponse.json(venues)),
      http.post('*/api/organizer/events', () => HttpResponse.json(managed(), { status: 201 })),
      http.post('*/api/organizer/events/7/submit', () => HttpResponse.json(managed({ status: 'IN_REVIEW' }))),
      http.get('*/api/organizer/events/7', () => HttpResponse.json(managed({ status: 'IN_REVIEW' }))),
    )

    const { user, router } = renderApp('/organizador/eventos/nuevo')
    await user.type(await screen.findByLabelText('Nombre'), 'Noches de Cámara')
    await user.selectOptions(screen.getByLabelText('Recinto'), '5')
    fireEvent.change(screen.getByLabelText('Fecha y hora'), { target: { value: '2027-03-01T20:00' } })
    fireEvent.change(screen.getByLabelText('Apertura de venta'), { target: { value: '2027-02-01T12:00' } })
    fireEvent.change(screen.getByLabelText('Cierre de venta'), { target: { value: '2027-02-01T14:00' } })
    await user.click(await screen.findByRole('checkbox', { name: 'Platea' }))
    await user.type(screen.getByLabelText('Precio de Platea (€)'), '58')
    await user.click(screen.getByRole('button', { name: 'Enviar a revisión' }))

    await waitFor(() => expect(router.state.location.pathname).toBe('/organizador/eventos/7'))
    expect(await screen.findByText('En revisión')).toBeInTheDocument()
  })
})
