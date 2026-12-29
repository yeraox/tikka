import { fireEvent, screen, waitFor, within } from '@testing-library/react'
import { http, HttpResponse } from 'msw'
import { describe, expect, it } from 'vitest'
import { adminAccount, anEvent, at, buyer, card, catalogList, organizerAccount, problem, session } from '../../test/fixtures'
import { renderApp } from '../../test/render'
import { server } from '../../test/server'

const DAY = 60 * 24

const managed = (overrides: Record<string, unknown> = {}) => ({
  id: 7, name: 'Noches de Cámara', venueId: 5, venueName: 'Teatro Alameda', status: 'APPROVED', startsAt: at(DAY * 30),
  saleOpensAt: at(-DAY), saleClosesAt: at(-DAY + 120), purchaseLimit: 4, rejectionReason: null, category: 'MUSIC',
  sales: { sold: 12, capacity: 100, revenue: '696.00' },
  zones: [{ zoneId: 11, zoneName: 'Platea', type: 'SEATED', price: '58.00', capacity: null }], ...overrides,
})

const venues = [{ id: 5, name: 'Teatro Alameda', zones: [{ id: 11, name: 'Platea', type: 'SEATED' }] }]

function organizing(...events: ReturnType<typeof managed>[]) {
  session(organizerAccount)
  server.use(
    http.get('*/api/organizer/events', () => HttpResponse.json(events)),
    http.get('*/api/organizer/venues', () => HttpResponse.json(venues)),
    ...events.map((e) => http.get(`*/api/organizer/events/${e.id}`, () => HttpResponse.json(e))),
  )
}

describe('Buyers see when the sale ends (case 39)', () => {
  it('an open sale says until when', async () => {
    session(buyer)
    anEvent({ saleClosesAt: at(90) })

    renderApp('/eventos/1')

    expect(await screen.findByText(/^Venta abierta hasta el /)).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Comprar entradas' })).toBeInTheDocument()
  })

  it('a closed sale cannot be entered although the event is days away', async () => {
    session(buyer)
    anEvent({ saleClosesAt: at(-1) })

    renderApp('/eventos/1')

    expect(await screen.findByRole('button', { name: 'Venta cerrada' })).toBeDisabled()
    expect(screen.queryByRole('link', { name: 'Comprar entradas' })).not.toBeInTheDocument()
  })

  it('a reservation made before the closing can still be finished', async () => {
    session(buyer)
    anEvent({ saleClosesAt: at(-1) }, {}, { held: 2 })
    server.use(http.get('*/api/reservations', () => HttpResponse.json([
      { id: 'r-1', eventId: 1, zoneId: 13, seatIds: [], quantity: 2, expiresAt: at(5), extended: false, status: 'HELD' }])))

    renderApp('/eventos/1')

    expect(await screen.findByRole('link', { name: 'Termina tu compra' })).toBeInTheDocument()
  })

  it('the catalogue tells closed, sold out and open apart', async () => {
    session(null)
    catalogList([
      card({ id: 1, name: 'Abierto' }),
      card({ id: 2, name: 'Cerrado', saleState: 'CLOSED', saleClosesAt: at(-1) }),
      card({ id: 3, name: 'Lleno', saleState: 'SOLD_OUT' }),
    ])

    renderApp('/')

    expect(await screen.findByRole('link', { name: /Abierto.*En venta/ })).toBeInTheDocument()
    expect(screen.getByRole('link', { name: /Cerrado.*Venta cerrada/ })).toBeInTheDocument()
    expect(screen.getByRole('link', { name: /Lleno.*Agotado/ })).toBeInTheDocument()
  })
})

describe('Choosing the sale hours', () => {
  const fill = (opens: string, closes: string) => {
    fireEvent.change(screen.getByLabelText('Fecha y hora'), { target: { value: '2031-03-01T20:00' } })
    fireEvent.change(screen.getByLabelText('Apertura de venta'), { target: { value: opens } })
    fireEvent.change(screen.getByLabelText('Cierre de venta'), { target: { value: closes } })
  }

  it.each([
    ['2031-02-01T12:00', '2031-02-01T12:00', 'El cierre tiene que ser después de la apertura.'],
    ['2031-02-01T12:00', '2031-02-01T14:01', 'La venta puede durar 2 horas como máximo.'],
    ['2031-03-01T18:00', '2031-03-01T19:01', 'La venta tiene que cerrar al menos 1 hora antes del evento.'],
  ])('from %s to %s: %s', async (opens, closes, message) => {
    organizing()
    const { user } = renderApp('/organizador/eventos/nuevo')
    await screen.findByLabelText('Cierre de venta')

    fill(opens, closes)
    await user.click(screen.getByRole('button', { name: 'Guardar borrador' }))

    expect(await screen.findByText(message)).toBeInTheDocument()
  })
})

describe('Opening the sale again (case 42)', () => {
  it('a closed sale with places left can be opened again, even with tickets sold', async () => {
    organizing(managed())
    let body: unknown
    server.use(http.post('*/api/organizer/events/7/reopen', async ({ request }) => {
      body = await request.json()
      return HttpResponse.json(managed({ saleOpensAt: at(DAY), saleClosesAt: at(DAY + 120) }))
    }))

    const { user } = renderApp('/organizador/eventos/7')
    const form = within(await screen.findByRole('form', { name: 'Volver a abrir la venta' }))
    const opens = new Date(Date.now() + DAY * 60_000)
    const local = (d: Date) => new Date(d.getTime() - d.getTimezoneOffset() * 60_000).toISOString().slice(0, 16)
    const closes = new Date(opens.getTime() + 2 * 3_600_000)
    fireEvent.change(form.getByLabelText('Nueva apertura'), { target: { value: local(opens) } })
    fireEvent.change(form.getByLabelText('Nuevo cierre'), { target: { value: local(closes) } })
    await user.click(form.getByRole('button', { name: 'Abrir otra vez' }))

    expect(await screen.findByText('La venta se abrirá otra vez.')).toBeInTheDocument()
    expect(body).toEqual({ saleOpensAt: new Date(local(opens)).toISOString(), saleClosesAt: new Date(local(closes)).toISOString() })
    expect(screen.queryByRole('form', { name: 'Volver a abrir la venta' })).not.toBeInTheDocument()
  })

  it('says why it could not be opened', async () => {
    organizing(managed())
    server.use(http.post('*/api/organizer/events/7/reopen', () => problem(409, 'SALE_OPENING_TOO_CLOSE')))

    const { user } = renderApp('/organizador/eventos/7')
    const form = within(await screen.findByRole('form', { name: 'Volver a abrir la venta' }))
    fireEvent.change(form.getByLabelText('Nueva apertura'), { target: { value: '2027-01-20T10:00' } })
    fireEvent.change(form.getByLabelText('Nuevo cierre'), { target: { value: '2027-01-20T12:00' } })
    await user.click(form.getByRole('button', { name: 'Abrir otra vez' }))

    expect(await form.findByRole('alert')).toHaveTextContent('La venta coincide con la de otro evento o está a menos de 30 minutos de ella.')
  })

  it('once it has closed without sales it says so, and the list leads to it', async () => {
    organizing(managed({ sales: { sold: 0, capacity: 100, revenue: '0.00' } }), managed({ id: 8, name: 'Gala', saleClosesAt: at(60) }))

    const { user } = renderApp('/organizador')
    const links = await screen.findAllByRole('link', { name: /Volver a abrir la venta/ })
    expect(links).toHaveLength(1)
    await user.click(links[0])

    expect(await screen.findByText('La venta ha terminado: puedes abrirla otra vez, o cambiar el nombre y la fecha.')).toBeInTheDocument()
    expect(screen.queryByText(/Con la venta abierta/)).not.toBeInTheDocument()
  })

  it.each([
    ['open', { saleClosesAt: at(60) }],
    ['sold out', { sales: { sold: 100, capacity: 100, revenue: '5800.00' } }],
    ['a draft', { status: 'DRAFT', sales: { sold: 0, capacity: 100, revenue: '0.00' } }],
  ])('is not offered when it is %s', async (_state, overrides) => {
    organizing(managed(overrides))

    renderApp('/organizador/eventos/7')

    expect(await screen.findByLabelText('Nombre')).toBeInTheDocument()
    expect(screen.queryByRole('form', { name: 'Volver a abrir la venta' })).not.toBeInTheDocument()
  })

  it('with a ticket sold the event cannot be changed and it says why', async () => {
    organizing(managed({ saleClosesAt: at(60) }))

    renderApp('/organizador/eventos/7')

    expect(await screen.findByLabelText('Nombre')).toBeDisabled()
    expect(screen.getByLabelText('Fecha y hora')).toBeDisabled()
    expect(screen.getByText('Ya hay entradas vendidas: el evento no se puede cambiar.')).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Guardar borrador' })).not.toBeInTheDocument()
  })
})

describe('Organizer summary (case 48)', () => {
  it('sums up the sales and how many events there are in each state', async () => {
    organizing(
      managed(),
      managed({ id: 8, name: 'Gala', sales: { sold: 3, capacity: 50, revenue: '120.50' } }),
      managed({ id: 9, name: 'Boceto', status: 'DRAFT', sales: { sold: 0, capacity: 10, revenue: '0.00' } }),
    )

    renderApp('/organizador')

    const summary = within(await screen.findByRole('region', { name: 'Resumen' }))
    expect(summary.getByText('15')).toBeInTheDocument()
    expect(summary.getByText(/816,50/)).toBeInTheDocument()
    expect(summary.getByText('Aprobado').nextSibling).toHaveTextContent('2')
    expect(summary.getByText('Borrador').nextSibling).toHaveTextContent('1')
    const row = screen.getByRole('row', { name: /Noches de Cámara/ })
    expect(row).toHaveTextContent('12 de 100')
    expect(row).toHaveTextContent('696,00')
  })
})

describe('Administrator', () => {
  it('sees when the sale closes (case 40)', async () => {
    session(adminAccount)
    const event = managed({ status: 'IN_REVIEW', organizerEmail: 'organizer@tikka.test', saleOpensAt: at(DAY), saleClosesAt: at(DAY + 60) })
    server.use(
      http.get('*/api/admin/events', () => HttpResponse.json([event])),
      http.get('*/api/admin/events/7', () => HttpResponse.json(event)),
    )

    const { user } = renderApp('/admin')
    await user.click(await screen.findByRole('button', { name: /Noches de Cámara/ }))

    expect(await screen.findByText('Cierre de venta')).toBeInTheDocument()
  })
})

describe('My tickets (case 47)', () => {
  const ticket = (eventId: number, eventName: string, startsAt: string) =>
    ({ code: `TKK-${eventId}`, orderId: `o-${eventId}`, eventId, eventName, startsAt, zoneName: 'Pista', row: null, number: null })

  const names = (region: HTMLElement) => within(region).getAllByRole('heading', { level: 3 }).map((h) => h.firstChild?.textContent)

  it('upcoming ones come first, the closest on top; then the past ones, the latest on top', async () => {
    session(buyer)
    server.use(http.get('*/api/tickets', () => HttpResponse.json([
      ticket(1, 'Hace un mes', at(-DAY * 30)), ticket(2, 'En un mes', at(DAY * 30)), ticket(3, 'Ayer', at(-DAY)), ticket(4, 'Mañana', at(DAY)),
    ])))

    renderApp('/entradas')

    await waitFor(() => expect(screen.getAllByRole('heading', { level: 2 }).map((h) => h.textContent)).toEqual(['Próximas', 'Pasadas']))
    expect(names(screen.getByRole('region', { name: 'Próximas' }))).toEqual(['Mañana', 'En un mes'])
    expect(names(screen.getByRole('region', { name: 'Pasadas' }))).toEqual(['Ayer', 'Hace un mes'])
  })

  it('a section with nothing is not shown', async () => {
    session(buyer)
    server.use(http.get('*/api/tickets', () => HttpResponse.json([ticket(4, 'Mañana', at(DAY))])))

    renderApp('/entradas')

    expect(await screen.findByRole('region', { name: 'Próximas' })).toBeInTheDocument()
    expect(screen.queryByRole('region', { name: 'Pasadas' })).not.toBeInTheDocument()
  })
})
