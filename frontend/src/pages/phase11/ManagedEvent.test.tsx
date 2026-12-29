import { screen, waitFor, within } from '@testing-library/react'
import { http, HttpResponse } from 'msw'
import { describe, expect, it } from 'vitest'
import { at, adminAccount, problem, session } from '../../test/fixtures'
import { managed, organizing, theatre } from '../../test/manage'
import { renderApp } from '../../test/render'
import { server } from '../../test/server'

/** Phase 11, cases 114 to 120: what the organizer can do in each state. */
const HOUR = 60
const stadium = { id: 6, name: 'Estadio', type: 'STADIUM', zones: [101, 102].map((id) => ({ id, name: `Grada Baja ${id}`, type: 'SEATED' })) }
const another = { id: 8, name: 'Otro estadio', type: 'STADIUM', zones: [201, 202].map((id) => ({ id, name: `Grada Baja ${id}`, type: 'SEATED' })) }
const zoneOf = (id: number, price: string) => ({ zoneId: id, zoneName: `Grada Baja ${id}`, type: 'SEATED', price, capacity: null })

describe('An approved event is a page to read (114, 115)', () => {
  it.each([
    ['before the sale', {}],
    ['during it', { saleOpensAt: at(-30), saleClosesAt: at(60) }],
    ['after it', { saleOpensAt: at(-3 * HOUR), saleClosesAt: at(-HOUR) }],
  ])('%s there is no form with its data', async (_when, hours) => {
    organizing([managed(hours)])

    renderApp('/organizador/eventos/7')

    expect(await screen.findByRole('heading', { level: 1, name: 'Noches de Cámara' })).toBeInTheDocument()
    expect(screen.getByText('Teatro Alameda')).toBeInTheDocument()
    expect(screen.getByRole('row', { name: /Platea.*58,00/ })).toBeInTheDocument()
    expect(screen.queryByLabelText('Nombre')).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Guardar borrador' })).not.toBeInTheDocument()
  })

  it('with the sale over only the new hours are asked for', async () => {
    organizing([managed({ saleOpensAt: at(-3 * HOUR), saleClosesAt: at(-HOUR) })])

    renderApp('/organizador/eventos/7')

    const form = await screen.findByRole('form', { name: 'Volver a abrir la venta' })
    expect(within(form).getAllByLabelText(/Nuev/)).toHaveLength(2)
    expect(screen.queryByLabelText(/Precio/)).not.toBeInTheDocument()
  })
})

describe('Taking an event back from review (116)', () => {
  it('makes it a draft that can be edited', async () => {
    organizing([managed({ status: 'IN_REVIEW' })])
    server.use(http.post('*/api/organizer/events/7/withdraw', () => HttpResponse.json(managed({ status: 'DRAFT' }))))

    const { user } = renderApp('/organizador/eventos/7')
    await user.click(await screen.findByRole('button', { name: 'Retirar de revisión' }))

    expect(await screen.findByLabelText('Nombre')).toBeEnabled()
    expect(screen.getByText('Borrador')).toBeInTheDocument()
  })

  it('if it was approved meanwhile, it says so', async () => {
    organizing([managed({ status: 'IN_REVIEW' })])
    server.use(http.post('*/api/organizer/events/7/withdraw', () => problem(409, 'INVALID_STATE')))

    const { user } = renderApp('/organizador/eventos/7')
    await user.click(await screen.findByRole('button', { name: 'Retirar de revisión' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('Este evento no está en un estado que lo permita.')
  })
})

describe('Deleting an event (117)', () => {
  it.each(['DRAFT', 'REJECTED'])('a %s one, after confirming it', async (status) => {
    organizing([managed({ status })])
    let deleted = false
    server.use(http.delete('*/api/organizer/events/7', () => { deleted = true; return new HttpResponse(null, { status: 204 }) }))

    const { user, router } = renderApp('/organizador/eventos/7')
    await user.click(await screen.findByRole('button', { name: 'Borrar' }))
    expect(deleted).toBe(false)
    await user.click(within(screen.getByRole('dialog')).getByRole('button', { name: 'Borrar evento' }))

    await waitFor(() => expect(router.state.location.pathname).toBe('/organizador'))
    expect(deleted).toBe(true)
  })

  it.each(['IN_REVIEW', 'APPROVED'])('is not offered for one %s', async (status) => {
    organizing([managed({ status })])

    renderApp('/organizador/eventos/7')

    expect(await screen.findByRole('heading', { name: 'Noches de Cámara' })).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Borrar' })).not.toBeInTheDocument()
  })
})

describe('The price of a whole stand (118, 119)', () => {
  const whole = () => screen.findByLabelText('Precio de todas las de Grada Baja (€)')

  it('is gone on changing the venue', async () => {
    organizing([managed({ status: 'DRAFT', venueId: 6, zones: [] })], [theatre, stadium, another])

    const { user } = renderApp('/organizador/eventos/7')
    await user.type(await whole(), '30')
    await user.selectOptions(screen.getByLabelText('Recinto'), '8')

    expect(await whole()).toHaveValue('')
    await user.selectOptions(screen.getByLabelText('Recinto'), '6')
    expect(await whole()).toHaveValue('')
    expect(screen.getByRole('checkbox', { name: 'Grada Baja 101', hidden: true })).not.toBeChecked()
  })

  it('shows the one that is stored when all the sections cost the same', async () => {
    organizing([managed({ status: 'DRAFT', venueId: 6, zones: [zoneOf(101, '30.00'), zoneOf(102, '30.00')] })], [stadium])

    renderApp('/organizador/eventos/7')

    expect(await whole()).toHaveValue('30')
  })

  it('and says that there are several when they do not', async () => {
    organizing([managed({ status: 'DRAFT', venueId: 6, zones: [zoneOf(101, '30.00'), zoneOf(102, '45.00')] })], [stadium])

    renderApp('/organizador/eventos/7')

    expect(await whole()).toHaveValue('')
    expect(await whole()).toHaveAttribute('placeholder', 'Varios precios')
  })
})

describe('Administrator (120)', () => {
  it('is told that sales must be 30 minutes apart', async () => {
    session(adminAccount)
    const event = managed({ status: 'IN_REVIEW', organizerEmail: 'organizer@tikka.test' })
    server.use(
      http.get('*/api/admin/events', () => HttpResponse.json([event])),
      http.get('*/api/admin/events/7', () => HttpResponse.json(event)),
      http.get('*/api/admin/events/9', () => HttpResponse.json(managed({ id: 9, name: 'Gala' }))),
      http.post('*/api/admin/events/7/approve', () =>
        HttpResponse.json({ status: 409, code: 'SALE_OPENING_TOO_CLOSE', conflictingEventId: 9 }, { status: 409 })),
    )

    const { user } = renderApp('/admin')
    await user.click(await screen.findByRole('button', { name: /Noches de Cámara/ }))
    await user.click(await screen.findByRole('button', { name: 'Aprobar' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('30 minutos')
  })
})
