import { screen, waitFor, within } from '@testing-library/react'
import { http, HttpResponse } from 'msw'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { calendarFile } from '../../lib/calendarFile'
import { planFor, turnOf } from '../../lib/venuePlans'
import { fromVenueInput } from '../../lib/venueTime'
import { anEvent, at, buyer, card, catalogList, problem, seat, session } from '../../test/fixtures'
import { renderApp } from '../../test/render'
import { server } from '../../test/server'

const DAY = 60 * 24

const ticket = (overrides: Record<string, unknown> = {}) => ({
  code: 'AAAA-BBBB-CCCC', orderId: 'o1', eventId: 1, eventName: 'Noches de Cámara', startsAt: at(DAY * 7), zoneName: 'Platea', row: 'C', number: 4,
  durationMinutes: 90, category: 'MUSIC', cover: null, venueName: 'Teatro Alameda', venueType: 'THEATRE', zoneId: 11, seatId: 104, ...overrides,
})
const pair = [ticket(), ticket({ code: 'DDDD-EEEE-FFFF', number: 5, seatId: 105 })]
const tickets = (list: unknown[], refunds: unknown[] = []) => server.use(
  http.get('*/api/tickets', () => HttpResponse.json(list)), http.get('*/api/orders/refunds', () => HttpResponse.json(refunds)))
const seats = [seat(101, 'C', 3), seat(104, 'C', 4, 'SOLD'), seat(105, 'C', 5, 'SOLD'), seat(106, 'C', 6)]

beforeEach(() => session(buyer))

describe('Catalogue panel (case 153)', () => {
  const cards = [
    card({ id: 1, name: 'Barato', minPrice: 15, startsAt: at(DAY * 20) }),
    card({ id: 2, name: 'Caro', minPrice: 90, startsAt: at(DAY * 5) }),
    card({ id: 3, name: 'Pronto', minPrice: 40, startsAt: at(DAY * 10), saleState: 'NOT_YET', saleOpensAt: at(DAY), saleClosesAt: at(DAY + 60) }),
  ]
  const names = () => within(screen.getByRole('list', { name: 'Eventos' })).getAllByRole('link').map((l) => ['Barato', 'Caro', 'Pronto'].find((n) => l.textContent?.includes(n)))

  it('filters by state and price, and each active filter can be taken away', async () => {
    catalogList(cards)
    const { user, router } = renderApp('/eventos')
    await screen.findByRole('list', { name: 'Eventos' })

    await user.click(screen.getByRole('button', { name: /Filtros/ }))
    await user.selectOptions(screen.getByLabelText('Estado'), 'En venta')
    await user.type(screen.getByLabelText('Precio máximo (€)'), '50')
    await waitFor(() => expect(names()).toEqual(['Barato']))
    expect(router.state.location.search).toBe('?estado=venta&precio=50')

    await user.click(screen.getByRole('button', { name: /Quitar filtro: Hasta 50,00/ }))
    await waitFor(() => expect(names()).toEqual(['Barato', 'Caro']))
  })

  it('filters by dates and orders by price, from the address', async () => {
    catalogList(cards)
    renderApp(`/eventos?hasta=${at(DAY * 12).slice(0, 10)}&orden=precio`)

    await screen.findByRole('list', { name: 'Eventos' })
    expect(names()).toEqual(['Pronto', 'Caro'])
  })

  it('an event with several dates says how many', async () => {
    catalogList([card({ functions: 4, lastStartsAt: at(DAY * 12) })])
    renderApp('/eventos')

    expect(await screen.findByText('4 fechas')).toBeInTheDocument()
  })
})

describe('Home of the buyer (case 154)', () => {
  it('shows the next ticket with a countdown, what is on sale, what opens and what may be liked', async () => {
    tickets([ticket({ startsAt: at(DAY * 2 + 60) })])
    catalogList([
      card({ id: 1, name: 'Noches de Cámara' }), card({ id: 2, name: 'En la calle', category: 'SPORT' }),
      card({ id: 3, name: 'Otra música', saleState: 'NOT_YET', saleOpensAt: at(DAY), saleClosesAt: at(DAY + 60) }),
    ])
    renderApp('/')

    const next = within(await screen.findByRole('region', { name: 'Tu próxima entrada' }))
    expect(next.getByText('Noches de Cámara')).toBeInTheDocument()
    expect(next.getByText(/Faltan 2 días/)).toBeInTheDocument()
    expect(within(await screen.findByRole('region', { name: 'A la venta ahora' })).getByText('En la calle')).toBeInTheDocument()
    expect(within(screen.getByRole('region', { name: 'Próximas aperturas' })).getByText('Otra música')).toBeInTheDocument()
    const liked = within(screen.getByRole('region', { name: 'Puede que te guste' }))
    expect(liked.getByText('Otra música')).toBeInTheDocument()
    expect(liked.queryByText('En la calle')).not.toBeInTheDocument()
  })

  it('has no empty sections, and works without a session', async () => {
    session(null)
    catalogList([card({ id: 2, name: 'En la calle' })])
    renderApp('/')

    expect(await screen.findByRole('region', { name: 'A la venta ahora' })).toBeInTheDocument()
    expect(screen.queryByRole('region', { name: 'Tu próxima entrada' })).not.toBeInTheDocument()
    expect(screen.queryByRole('region', { name: 'Próximas aperturas' })).not.toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Ver todos los eventos' })).toHaveAttribute('href', '/eventos')
  })
})

describe('Dates of an event (case 126)', () => {
  it('lists them and each one is a page to buy on', async () => {
    const functions = [{ id: 1, startsAt: at(DAY * 7) }, { id: 2, startsAt: at(DAY * 8) }]
    anEvent({ functions })
    anEvent({ id: 2, functions, startsAt: functions[1].startsAt })
    const { user, router } = renderApp('/eventos/1')

    const dates = within(await screen.findByRole('navigation', { name: 'Fechas del evento' }))
    expect(dates.getAllByRole('link')).toHaveLength(2)
    await user.click(dates.getAllByRole('link')[1])

    await waitFor(() => expect(router.state.location.pathname).toBe('/eventos/2'))
  })
})

describe('Plan before the sale opens (case 152)', () => {
  it('shows the seats without letting choose any', async () => {
    anEvent({ saleOpensAt: at(DAY), saleClosesAt: at(DAY + 60) })
    server.use(http.get('*/api/events/1/zones/11/seats', () => HttpResponse.json(seats)))
    const { user } = renderApp('/eventos/1')

    await user.click(await screen.findByRole('link', { name: 'Mirar el plano' }))
    await user.click(await screen.findByRole('button', { name: /^Platea, / }))

    const map = within(await screen.findByRole('group', { name: 'Asientos de Platea' }))
    expect(map.getByRole('img', { name: /fila C, asiento 3/i })).toBeInTheDocument()
    expect(map.queryByRole('button')).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: /Reservar/ })).not.toBeInTheDocument()
  })
})

describe('Seats turned to the stage (case 156)', () => {
  it('the front ones look up; those on a side, to it', () => {
    const arena = planFor('ARENA', ['Grada Baja 107', 'Grada Baja 101'], true, 'MUSIC')
    expect(turnOf(arena, 'Grada Baja 107')).toBe(0)
    const side = turnOf(arena, 'Grada Baja 101')
    expect(side).toBeLessThan(0)
    expect(side).toBeGreaterThanOrEqual(-90)
    const match = planFor('STADIUM', ['Grada Baja 101'], true, 'SPORT')
    expect(Math.abs(turnOf(match, 'Grada Baja 101'))).toBeGreaterThanOrEqual(150)
  })

  it('the rows turn, the letters and numbers do not, and a small plan says where it is', async () => {
    anEvent({ venue: { id: 3, name: 'Arena', type: 'ARENA' }, zones: [{ id: 11, name: 'Grada Baja 101', type: 'SEATED', price: 30 }] })
    server.use(http.get('*/api/events/1/zones/11/seats', () => HttpResponse.json(seats)),
      http.get('*/api/events/1/recommendations', () => HttpResponse.json([])))
    const { user } = renderApp('/eventos/1/plazas?cantidad=2')

    await user.click(await screen.findByRole('button', { name: /^Grada Baja 101, / }))
    const map = await screen.findByRole('group', { name: 'Asientos de Grada Baja 101' })
    const turn = Number(map.style.getPropertyValue('--turn').replace('deg', ''))

    expect(turn).not.toBe(0)
    expect(within(map).getAllByText('C')[0]).toHaveClass('upright')
    expect(within(map).getByText('3')).toHaveClass('upright')
    expect(screen.getByRole('img', { name: 'Grada Baja 101 en el plano' })).toBeInTheDocument()
  })
})

describe('The tickets of a purchase together (cases 155 and 158)', () => {
  it('shows every code and marks the seats on the plan', async () => {
    tickets(pair)
    anEvent()
    server.use(http.get('*/api/events/1/zones/11/seats', () => HttpResponse.json(seats)))
    const { user } = renderApp('/entradas')

    await user.click(await screen.findByRole('link', { name: 'Ver las 2 juntas' }))

    await screen.findByRole('button', { name: 'Imprimir' })
    expect(screen.getByText('AAAA-BBBB-CCCC')).toBeInTheDocument()
    expect(screen.getByText('DDDD-EEEE-FFFF')).toBeInTheDocument()
    const map = within(await screen.findByRole('group', { name: 'Asientos de Platea' }))
    expect(map.getByRole('img', { name: /asiento 4, tu selección/i })).toBeInTheDocument()
    expect(map.getByRole('img', { name: /asiento 3, libre/i })).toBeInTheDocument()
  })

  it('the calendar file has the right hours, and the browser prints', async () => {
    tickets(pair)
    anEvent()
    server.use(http.get('*/api/events/1/zones/11/seats', () => HttpResponse.json(seats)))
    const print = vi.spyOn(window, 'print').mockImplementation(() => {})
    const { user } = renderApp('/entradas/compra/o1')

    await user.click(await screen.findByRole('button', { name: 'Imprimir' }))
    expect(print).toHaveBeenCalledOnce()
    expect(screen.getByRole('link', { name: 'Guardar en el calendario' })).toHaveAttribute('download', 'noches-de-camara.ics')

    const file = calendarFile({ name: 'Rock, y más; aquí', startsAt: '2027-02-13T20:00:00Z', durationMinutes: 90, venue: 'Teatro Alameda', id: 'o1', details: 'fila C' })
    expect(file).toContain('DTSTART:20270213T200000Z\r\n')
    expect(file).toContain('DTEND:20270213T213000Z\r\n')
    expect(file).toContain('SUMMARY:Rock\\, y más\\; aquí\r\n')
  })

  it('what was cancelled is seen with its reason and the money given back', async () => {
    tickets([], [{ orderId: 'o2', eventName: 'Rock al aire', startsAt: at(DAY), quantity: 2, amount: '100.00', reason: 'Lluvia' }])
    renderApp('/entradas')

    const refunds = within(await screen.findByRole('region', { name: 'Devueltas' }))
    expect(refunds.getByText('Rock al aire')).toBeInTheDocument()
    expect(refunds.getByText(/100,00/)).toBeInTheDocument()
    expect(refunds.getByText(/Lluvia/)).toBeInTheDocument()
  })
})

describe('Changing the date of a purchase (case 129)', () => {
  const functions = [{ id: 1, startsAt: at(DAY * 7) }, { id: 2, startsAt: at(DAY * 8) }]
  const free = [seat(104, 'C', 4), seat(105, 'C', 5), seat(106, 'C', 6)]

  it('chooses the date and as many seats as were bought', async () => {
    tickets(pair)
    anEvent({ functions })
    server.use(http.get('*/api/events/1/zones/11/seats', () => HttpResponse.json(seats)),
      http.get('*/api/events/2/zones/11/seats', () => HttpResponse.json(free)))
    let body: unknown
    server.use(http.post('*/api/orders/o1/function', async ({ request }) => {
      body = await request.json()
      return HttpResponse.json({ id: 'o1', status: 'PAID', eventId: 2, tickets: [] })
    }))
    const { user, router } = renderApp('/entradas/compra/o1')

    await user.click(await screen.findByRole('link', { name: 'Cambiar de fecha' }))
    await user.click(await screen.findByRole('radio', { name: /./ }))
    const confirm = await screen.findByRole('button', { name: 'Cambiar a esta fecha' })
    expect(confirm).toBeDisabled()
    await user.click(await screen.findByRole('button', { name: /asiento 5/i }))
    await user.click(screen.getByRole('button', { name: /asiento 6/i }))
    await user.click(confirm)

    await waitFor(() => expect(body).toEqual({ eventId: 2, seatIds: [105, 106], accessibilityDeclared: false }))
    await waitFor(() => expect(router.state.location.pathname).toBe('/entradas/compra/o1'))
  })

  it('says so when someone was faster, and keeps the purchase', async () => {
    tickets(pair)
    anEvent({ functions })
    server.use(http.get('*/api/events/2/zones/11/seats', () => HttpResponse.json(free)),
      http.post('*/api/orders/o1/function', () => problem(409, 'SEATS_UNAVAILABLE')))
    const { user } = renderApp('/entradas/compra/o1/cambiar')

    await user.click(await screen.findByRole('radio', { name: /./ }))
    await user.click(await screen.findByRole('button', { name: /asiento 5/i }))
    await user.click(screen.getByRole('button', { name: /asiento 6/i }))
    await user.click(screen.getByRole('button', { name: 'Cambiar a esta fecha' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('Alguien ha sido más rápido')
  })

  it('is not offered with less than 48 hours left, which is when it can no longer be done', async () => {
    tickets(pair)
    anEvent({ functions: [functions[0], { id: 2, startsAt: at(60 * 47) }] })
    server.use(http.get('*/api/events/1/zones/11/seats', () => HttpResponse.json(seats)))
    renderApp('/entradas/compra/o1')

    await screen.findByRole('group', { name: 'Asientos de Platea' })
    expect(screen.queryByRole('link', { name: 'Cambiar de fecha' })).not.toBeInTheDocument()
  })

  it('is not offered in an event with a single date', async () => {
    tickets(pair)
    anEvent({ functions: functions.slice(0, 1) })
    server.use(http.get('*/api/events/1/zones/11/seats', () => HttpResponse.json(seats)))
    renderApp('/entradas/compra/o1')

    await screen.findByRole('group', { name: 'Asientos de Platea' })
    expect(screen.queryByRole('link', { name: 'Cambiar de fecha' })).not.toBeInTheDocument()
  })
})

describe('Profile (case 157)', () => {
  it('changes the name shown', async () => {
    let body: unknown
    server.use(http.put('*/api/auth/me', async ({ request }) => {
      body = await request.json()
      return HttpResponse.json({ ...buyer, displayName: 'Ana' })
    }))
    const { user } = renderApp('/cuenta')

    await user.type(await screen.findByLabelText('Nombre visible'), 'Ana')
    await user.click(screen.getByRole('button', { name: 'Guardar nombre' }))

    expect(await screen.findByText('Nombre guardado.')).toBeInTheDocument()
    expect(body).toEqual({ displayName: 'Ana' })
    expect(screen.getAllByText('Ana').length).toBeGreaterThan(0)
  })

  it('changes the password with the current one, and says when it is wrong', async () => {
    let wrong = true
    server.use(http.post('*/api/auth/password', () => (wrong ? problem(409, 'WRONG_PASSWORD') : new HttpResponse(null, { status: 204 }))))
    const { user } = renderApp('/cuenta')

    await user.type(await screen.findByLabelText('Contraseña actual'), 'correct horse')
    await user.type(screen.getByLabelText('Contraseña nueva'), 'corta')
    await user.click(screen.getByRole('button', { name: 'Cambiar contraseña' }))
    expect(await screen.findByText(/al menos 8 caracteres/)).toBeInTheDocument()

    await user.type(screen.getByLabelText('Contraseña nueva'), ' pero ahora larga')
    await user.click(screen.getByRole('button', { name: 'Cambiar contraseña' }))
    expect(await screen.findByText('La contraseña actual no es esa.')).toBeInTheDocument()

    wrong = false
    await user.click(screen.getByRole('button', { name: 'Cambiar contraseña' }))
    expect(await screen.findByText(/Contraseña cambiada/)).toBeInTheDocument()
  })
})

it('dates typed in the tests are those of the venue', () => {
  expect(fromVenueInput('2027-02-13T21:00')).toBe('2027-02-13T20:00:00.000Z')
})
