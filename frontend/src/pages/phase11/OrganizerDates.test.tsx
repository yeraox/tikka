import { screen, waitFor, within } from '@testing-library/react'
import { http, HttpResponse } from 'msw'
import { describe, expect, it } from 'vitest'
import { fromVenueInput, toVenueInput } from '../../lib/venueTime'
import { at } from '../../test/fixtures'
import { managed, organizing, theatre } from '../../test/manage'
import { renderApp } from '../../test/render'
import { server } from '../../test/server'

const DAY = 60 * 24
const EVENT = '/organizador/eventos/7'
const NEW = '/organizador/eventos/nuevo'

/** Ten in the morning, four days from now, in the time of the venue. */
const day = (days: number, time: string) => `${toVenueInput(at(DAY * days)).slice(0, 10)}T${time}`
const free = () => server.use(http.get('*/api/organizer/calendar', () => HttpResponse.json({ sales: [], venue: [] })))

function savingInto(sent: { body?: Record<string, unknown> }) {
  server.use(http.put('*/api/organizer/events/7', async ({ request }) => {
    sent.body = (await request.json()) as Record<string, unknown>
    return HttpResponse.json(managed({ status: 'DRAFT' }))
  }))
}

describe('Duration and dates of an event (cases 121 and 125)', () => {
  it('sends the duration and every other date', async () => {
    organizing([managed({ status: 'DRAFT', durationMinutes: 90, startsAt: fromVenueInput(day(30, '20:00')) })])
    free()
    const sent: { body?: Record<string, unknown> } = {}
    savingInto(sent)
    const { user } = renderApp(EVENT)

    expect(await screen.findByLabelText('Duración (minutos)')).toHaveValue(90)
    await user.click(screen.getByRole('button', { name: 'Añadir otra fecha' }))
    const other = screen.getByLabelText('Fecha 2')
    await user.type(other, day(31, '20:00'))
    await user.click(screen.getByRole('button', { name: 'Guardar borrador' }))

    await waitFor(() => expect(sent.body).toMatchObject({ durationMinutes: 90, otherDates: [fromVenueInput(day(31, '20:00'))] }))
  })

  it('says so when two dates are too close, without asking the API', async () => {
    organizing([managed({ status: 'DRAFT', durationMinutes: 90, startsAt: fromVenueInput(day(30, '20:00')) })])
    free()
    const { user } = renderApp(EVENT)

    await user.click(await screen.findByRole('button', { name: 'Añadir otra fecha' }))
    await user.type(screen.getByLabelText('Fecha 2'), day(30, '21:45'))
    await user.click(screen.getByRole('button', { name: 'Guardar borrador' }))

    expect(await screen.findByText(/30 minutos entre/)).toBeInTheDocument()
  })

  it('an added date can be taken away', async () => {
    organizing([managed({ status: 'DRAFT' })])
    free()
    const { user } = renderApp(EVENT)

    await user.click(await screen.findByRole('button', { name: 'Añadir otra fecha' }))
    await user.click(screen.getByRole('button', { name: 'Quitar la fecha 2' }))

    expect(screen.queryByLabelText('Fecha 2')).not.toBeInTheDocument()
  })

  it('an approved event shows each date with its sales', async () => {
    organizing([managed({ functions: [{ id: 7, startsAt: at(DAY * 30), sold: 12, capacity: 50 }, { id: 8, startsAt: at(DAY * 31), sold: 3, capacity: 50 }] })])
    server.use(http.get('*/api/organizer/events/7/sales', () => HttpResponse.json([])))
    renderApp(EVENT)

    const table = await screen.findByRole('table', { name: 'Fechas' })
    expect(within(table).getByText('12 de 50')).toBeInTheDocument()
    expect(within(table).getByText('3 de 50')).toBeInTheDocument()
  })
})

describe('What each venue hosts (cases 136 and 137)', () => {
  const stadium = { id: 6, name: 'Estadio Norte', type: 'STADIUM', categories: ['SPORT', 'MUSIC'],
    zones: [{ id: 21, name: 'Césped', type: 'GENERAL' }, { id: 22, name: 'Grada Baja 101', type: 'SEATED' }] }
  const hall = { ...theatre, categories: ['THEATRE', 'DANCE', 'MUSIC'] }

  it('offers only the categories of the venue, and leaves one that fits', async () => {
    organizing([], [hall, stadium])
    free()
    const { user } = renderApp(NEW)

    await user.selectOptions(await screen.findByLabelText('Recinto'), 'Estadio Norte')
    const category = screen.getByLabelText('Categoría')
    expect(within(category).getAllByRole('option').map((o) => o.textContent)).toEqual(['Música', 'Deporte'])

    await user.selectOptions(category, 'Deporte')
    await user.selectOptions(screen.getByLabelText('Recinto'), 'Teatro Alameda')
    expect(screen.getByLabelText('Categoría')).toHaveValue('MUSIC')
  })

  it('does not sell the pitch of a match', async () => {
    organizing([], [stadium])
    free()
    const { user } = renderApp(NEW)

    await user.selectOptions(await screen.findByLabelText('Recinto'), 'Estadio Norte')
    expect(screen.getByRole('checkbox', { name: 'Césped' })).toBeInTheDocument()
    await user.selectOptions(screen.getByLabelText('Categoría'), 'Deporte')

    expect(screen.queryByRole('checkbox', { name: 'Césped' })).not.toBeInTheDocument()
  })
})

describe('Own calendar of free hours (cases 139 and 140)', () => {
  it('shows only hours and halves, with the taken ones off', async () => {
    organizing([managed({ status: 'DRAFT', saleOpensAt: fromVenueInput(day(4, '10:00')), saleClosesAt: fromVenueInput(day(4, '12:00')) })])
    server.use(http.get('*/api/organizer/calendar', () => HttpResponse.json({
      sales: [{ startsAt: fromVenueInput(day(4, '17:00')), endsAt: fromVenueInput(day(4, '19:00')) }], venue: [],
    })))
    const { user } = renderApp(EVENT)

    await user.click(await screen.findByRole('button', { name: 'Elegir en el calendario: Apertura de venta' }))
    const hours = within(await screen.findByRole('group', { name: 'Horas' }))

    await waitFor(() => expect(hours.getByRole('button', { name: '17:30, ocupada' })).toBeDisabled())
    expect(hours.getByRole('button', { name: '19:00, ocupada' })).toBeDisabled()
    expect(hours.getByRole('button', { name: '19:30' })).toBeEnabled()
    expect(hours.queryByRole('button', { name: '19:15' })).not.toBeInTheDocument()
  })

  it('choosing the opening proposes the closing', async () => {
    organizing([managed({ status: 'DRAFT', saleOpensAt: fromVenueInput(day(4, '10:00')), saleClosesAt: fromVenueInput(day(4, '12:00')) })])
    server.use(http.get('*/api/organizer/calendar', () => HttpResponse.json({
      sales: [{ startsAt: fromVenueInput(day(4, '20:30')), endsAt: fromVenueInput(day(4, '22:00')) }], venue: [],
    })))
    const { user } = renderApp(EVENT)

    await user.click(await screen.findByRole('button', { name: 'Elegir en el calendario: Apertura de venta' }))
    const hours = within(await screen.findByRole('group', { name: 'Horas' }))
    await waitFor(() => expect(hours.getByRole('button', { name: '21:00, ocupada' })).toBeDisabled())
    await user.click(hours.getByRole('button', { name: '19:00' }))

    expect(screen.getByLabelText('Apertura de venta')).toHaveValue(day(4, '19:00'))
    // half an hour before the next sale, although two hours are allowed
    expect(screen.getByLabelText('Cierre de venta')).toHaveValue(day(4, '20:00'))
  })

  it('the hours of the event are those that its venue has free, with the time to get ready', async () => {
    organizing([managed({ status: 'DRAFT', durationMinutes: 120, startsAt: fromVenueInput(day(30, '09:00')) })])
    server.use(http.get('*/api/organizer/calendar', ({ request }) => {
      expect(new URL(request.url).searchParams.get('venueId')).toBe('5')
      return HttpResponse.json({ sales: [], venue: [{ startsAt: fromVenueInput(day(30, '18:00')), endsAt: fromVenueInput(day(30, '20:00')) }] })
    }))
    const { user } = renderApp(EVENT)

    await user.click(await screen.findByRole('button', { name: 'Elegir en el calendario: Fecha y hora' }))
    const hours = within(await screen.findByRole('group', { name: 'Horas' }))

    await waitFor(() => expect(hours.getByRole('button', { name: '14:30, ocupada' })).toBeDisabled())
    expect(hours.getByRole('button', { name: '14:00' })).toBeEnabled()
    expect(hours.getByRole('button', { name: '21:30, ocupada' })).toBeDisabled()
    expect(hours.getByRole('button', { name: '22:00' })).toBeEnabled()
  })
})

describe('Prices on the plan (case 135)', () => {
  it('the plan is next to the prices and says the price of each zone', async () => {
    organizing([managed({ status: 'DRAFT' })])
    free()
    const { user } = renderApp(EVENT)

    const plan = await screen.findByRole('group', { name: 'Plano de Teatro Alameda' })
    expect(within(plan).getByRole('button', { name: /Platea, 58,00/ })).toBeInTheDocument()

    await user.click(within(plan).getByRole('button', { name: /Platea/ }))
    expect(screen.getByRole('textbox', { name: 'Precio de Platea (€)' })).toHaveFocus()
  })
})

describe('Changes to an approved event and cancelling it (cases 141 to 144)', () => {
  const sales = () => server.use(http.get('*/api/organizer/events/7/sales', () => HttpResponse.json([])))

  it('asks for the changes with the reason, and shows them until they are decided', async () => {
    organizing([managed()])
    free()
    sales()
    let body: Record<string, unknown> | undefined
    server.use(http.post('*/api/organizer/events/7/changes', async ({ request }) => {
      body = (await request.json()) as Record<string, unknown>
      return HttpResponse.json(managed({ change: { reason: 'Se equivocaron', name: 'Otras noches', starts: [at(DAY * 30)], prices: { 11: 58 }, status: 'PENDING', answer: null, askedAt: at(0) } }))
    }))
    const { user } = renderApp(EVENT)

    await user.click(await screen.findByRole('button', { name: 'Pedir cambios' }))
    const name = screen.getByLabelText('Nombre')
    await user.clear(name)
    await user.type(name, 'Otras noches')
    await user.click(screen.getByRole('button', { name: 'Enviar petición' }))
    expect(await screen.findByText('Explica por qué hacen falta los cambios.')).toBeInTheDocument()
    await user.type(screen.getByLabelText('Motivo de los cambios'), 'Se equivocaron')
    await user.click(screen.getByRole('button', { name: 'Enviar petición' }))

    expect(await screen.findByText(/Cambios pendientes de respuesta/)).toBeInTheDocument()
    expect(body).toMatchObject({ name: 'Otras noches', reason: 'Se equivocaron', prices: [{ zoneId: 11, price: '58.00' }] })
    expect(screen.getByRole('button', { name: 'Retirar la petición' })).toBeInTheDocument()
  })

  it('is not offered once the sale has opened, nor in a sale that opens again', async () => {
    organizing([managed({ saleOpensAt: at(-10), saleClosesAt: at(60) })])
    sales()
    const first = renderApp(EVENT)
    await screen.findByRole('button', { name: 'Cancelar el evento' })
    expect(screen.queryByRole('button', { name: 'Pedir cambios' })).not.toBeInTheDocument()
    first.unmount()

    organizing([managed({ reopened: true })])
    renderApp(EVENT)
    await screen.findByRole('button', { name: 'Cancelar el evento' })
    expect(screen.queryByRole('button', { name: 'Pedir cambios' })).not.toBeInTheDocument()
  })

  it('cancelling warns of the refunds and needs a reason', async () => {
    organizing([managed({ sales: { sold: 12, capacity: 100, revenue: '696.00' } })])
    sales()
    server.use(http.post('*/api/organizer/events/7/cancel', () =>
      HttpResponse.json(managed({ status: 'CANCELLED', cancellationReason: 'Lluvia' }))))
    const { user } = renderApp(EVENT)

    await user.click(await screen.findByRole('button', { name: 'Cancelar el evento' }))
    const dialog = within(screen.getByRole('dialog'))
    expect(dialog.getByText(/devolverán 696,00/)).toBeInTheDocument()
    const confirm = dialog.getByRole('button', { name: 'Cancelar y devolver' })
    expect(confirm).toBeDisabled()
    await user.type(dialog.getByLabelText('Motivo'), 'Lluvia')
    await user.click(confirm)

    expect(await screen.findByText('Cancelado')).toBeInTheDocument()
    expect(screen.getByText(/Lluvia/)).toBeInTheDocument()
  })
})

describe('Sales by zone (case 159)', () => {
  it('shows what each zone has sold, on the plan and in the table, by date', async () => {
    organizing([managed({ functions: [{ id: 7, startsAt: at(DAY * 30), sold: 40, capacity: 100 }, { id: 8, startsAt: at(DAY * 31), sold: 5, capacity: 100 }],
      sales: { sold: 45, capacity: 200, revenue: '2610.00' } })])
    server.use(http.get('*/api/organizer/events/7/sales', () => HttpResponse.json([
      { functionId: 7, zoneId: 11, sold: 40, revenue: '2320.00', capacity: 100 }, { functionId: 8, zoneId: 11, sold: 5, revenue: '290.00', capacity: 100 }])))
    const { user } = renderApp(EVENT)

    const section = within(await screen.findByRole('region', { name: 'Ventas por zona' }))
    expect(section.getByText('45 de 200')).toBeInTheDocument()
    await user.selectOptions(section.getByLabelText('Fecha'), '8')

    expect(section.getByText('5 de 100')).toBeInTheDocument()
    expect(section.getByText(/290,00/)).toBeInTheDocument()
  })
})

describe('Cover (case 160)', () => {
  it('sends the one chosen in the gallery', async () => {
    organizing([managed({ status: 'DRAFT' })])
    free()
    const sent: { body?: Record<string, unknown> } = {}
    savingInto(sent)
    const { user } = renderApp(EVENT)

    const gallery = await screen.findByRole('group', { name: 'Portada' })
    expect(within(gallery).getByRole('radio', { name: 'Música 1' })).toBeChecked()
    await user.click(within(gallery).getByRole('radio', { name: 'Música 2' }))
    await user.click(screen.getByRole('button', { name: 'Guardar borrador' }))

    await waitFor(() => expect(sent.body).toMatchObject({ cover: 'music-2' }))
  })
})
