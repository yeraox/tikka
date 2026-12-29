import { fireEvent, screen, waitFor } from '@testing-library/react'
import type { UserEvent } from '@testing-library/user-event'
import { http, HttpResponse } from 'msw'
import { describe, expect, it } from 'vitest'
import { requestOf, draftOf, emptyDraft, validate, type EventDraft } from '../../features/manage/eventForm'
import type { EventRequest, ManagedEvent, Venue } from '../../api/types'
import { fromVenueInput, toVenueInput } from '../../lib/venueTime'
import { adminAccount, at, organizerAccount, problem, session } from '../../test/fixtures'
import { renderApp } from '../../test/render'
import { server } from '../../test/server'

const managed = (overrides: Record<string, unknown> = {}) => ({
  id: 7, name: 'Noches de Cámara', venueId: 5, venueName: 'Teatro Alameda', status: 'DRAFT', startsAt: '2027-03-01T19:00:00Z',
  saleOpensAt: '2027-02-01T11:00:00Z', saleClosesAt: '2027-02-01T13:00:00Z', sales: { sold: 0, capacity: 100, revenue: '0.00' },
  purchaseLimit: 4, rejectionReason: null, category: 'MUSIC',
  zones: [{ zoneId: 11, zoneName: 'Platea', type: 'SEATED', price: '58.00', capacity: null }], ...overrides,
})
const venue: Venue = { id: 5, name: 'Teatro Alameda', zones: [{ id: 11, name: 'Platea', type: 'SEATED' }, { id: 13, name: 'Pista', type: 'GENERAL' }] }
const draft = (price: string, capacity = ''): EventDraft => ({
  ...draftOf(managed() as ManagedEvent),
  zones: { 11: { selected: true, price, capacity: '' }, 13: { selected: capacity !== '', price: '10', capacity } },
})

async function fill(user: UserEvent) {
  await user.type(await screen.findByLabelText('Nombre'), 'Noches de Cámara')
  await user.selectOptions(screen.getByLabelText('Recinto'), '5')
  fireEvent.change(screen.getByLabelText('Fecha y hora'), { target: { value: '2027-03-01T20:00' } })
  fireEvent.change(screen.getByLabelText('Apertura de venta'), { target: { value: '2027-02-01T12:00' } })
  fireEvent.change(screen.getByLabelText('Cierre de venta'), { target: { value: '2027-02-01T14:00' } })
  await user.click(await screen.findByRole('checkbox', { name: 'Platea' }))
  await user.type(screen.getByLabelText('Precio de Platea (€)'), '58')
}

describe('Prices and capacities of the event form', () => {
  it.each(['0x10', '1e3', '12.345', '0.001', '123456789', ' ', '-5', '1.2.3'])('the price "%s" is refused on screen, not changed or sent', (price) => {
    expect(validate(draft(price), venue)['zone-11']).toBeDefined()
  })
  it.each(['12', '12.5', '12.50', '99999999.99'])('the price "%s" is right', (price) => {
    expect(validate(draft(price), venue)['zone-11']).toBeUndefined()
  })
  it.each(['1e3', '0x10', '100001', '2.5', '0'])('the capacity "%s" is refused on screen', (capacity) => {
    expect(validate(draft('10', capacity), venue)['zone-13']).toBeDefined()
  })
  it('a name longer than the API takes is refused on screen', () => {
    expect(validate({ ...draft('10'), name: 'x'.repeat(151) }, venue).name).toBeDefined()
  })
})

describe('The hours of the event form', () => {
  it('are those of the venue (Madrid), whatever the clock of the device says', () => {
    const summer = requestOf({ ...emptyDraft(), name: 'x', venueId: '5', startsAt: '2027-07-01T21:00', saleOpensAt: '2027-02-01T12:00', saleClosesAt: '2027-02-01T14:00' }, venue)
    expect(summer.startsAt).toBe('2027-07-01T19:00:00.000Z')
    expect(summer.saleOpensAt).toBe('2027-02-01T11:00:00.000Z')
    expect(draftOf(managed({ startsAt: '2027-07-01T19:00:00Z' }) as ManagedEvent).startsAt).toBe('2027-07-01T21:00')
  })

  it('are right around the two clock changes of the year', () => {
    const cases = [
      ['2027-03-28T01:30', '2027-03-28T00:30:00.000Z'], ['2027-03-28T03:30', '2027-03-28T01:30:00.000Z'],
      ['2027-10-31T01:30', '2027-10-30T23:30:00.000Z'], ['2027-10-31T03:30', '2027-10-31T02:30:00.000Z'],
    ]
    for (const [local, instant] of cases) {
      expect(fromVenueInput(local)).toBe(instant)
      expect(toVenueInput(instant)).toBe(local)
    }
  })

  it('changing only the name of an approved event does not move its sale by some seconds', async () => {
    const event = managed({ status: 'APPROVED', saleOpensAt: '2027-02-01T11:00:37.123456Z', saleClosesAt: '2027-02-01T13:00:37.123456Z', startsAt: '2027-03-01T19:00:41.5Z' })
    session(organizerAccount)
    let sent: EventRequest | undefined
    server.use(
      http.get('*/api/organizer/venues', () => HttpResponse.json([venue])),
      http.get('*/api/organizer/events/7', () => HttpResponse.json(event)),
      http.put('*/api/organizer/events/7', async ({ request }) => { sent = await request.json() as EventRequest; return HttpResponse.json(event) }),
    )

    const { user } = renderApp('/organizador/eventos/7')
    await user.type(await screen.findByLabelText('Nombre'), ' II')
    await user.click(screen.getByRole('button', { name: /^Guardar/ }))

    await waitFor(() => expect(sent).toBeDefined())
    expect(sent).toMatchObject({ saleOpensAt: event.saleOpensAt, saleClosesAt: event.saleClosesAt, startsAt: event.startsAt })
  })
})

describe('Saving a new event', () => {
  it('if it is created but cannot be sent to review, stays on the saved event and says why', async () => {
    session(organizerAccount)
    server.use(
      http.get('*/api/organizer/venues', () => HttpResponse.json([venue])),
      http.post('*/api/organizer/events', () => HttpResponse.json(managed(), { status: 201 })),
      http.get('*/api/organizer/events/7', () => HttpResponse.json(managed())),
      http.post('*/api/organizer/events/7/submit', () => problem(409, 'SALE_DATE_IN_PAST')),
    )

    const { user, router } = renderApp('/organizador/eventos/nuevo')
    await fill(user)
    await user.click(screen.getByRole('button', { name: 'Enviar a revisión' }))

    await waitFor(() => expect(router.state.location.pathname).toBe('/organizador/eventos/7'))
    expect(await screen.findByText('La apertura de venta ya ha pasado.')).toBeInTheDocument()
  })
})

describe('Reviewing at the same time as someone else', () => {
  it('when the other administrator decided first, the event leaves the queue', async () => {
    session(adminAccount)
    let decided = false
    const detail = { ...managed({ status: 'IN_REVIEW' }), organizerEmail: 'o@tikka.test' }
    server.use(
      http.get('*/api/admin/events', () => HttpResponse.json(decided ? [] : [{ id: 7, name: detail.name, venueName: detail.venueName, startsAt: at(9999), organizerEmail: 'o@tikka.test' }])),
      http.get('*/api/admin/events/7', () => HttpResponse.json(detail)),
      http.post('*/api/admin/events/7/approve', () => { decided = true; return problem(409, 'INVALID_STATE') }),
    )

    const { user } = renderApp('/admin')
    await user.click(await screen.findByRole('button', { name: /Noches de Cámara/ }))
    await user.click(await screen.findByRole('button', { name: 'Aprobar' }))

    expect(await screen.findByText(/no está en un estado que lo permita/)).toBeInTheDocument()
    await waitFor(() => expect(screen.queryByRole('button', { name: /Noches de Cámara/ })).not.toBeInTheDocument())
    expect(screen.getByText(/no está en un estado que lo permita/)).toBeInTheDocument()
  })
})

describe('Leaving the event form without saving', () => {
  const open = async () => {
    session(organizerAccount)
    server.use(
      http.get('*/api/organizer/venues', () => HttpResponse.json([venue])),
      http.get('*/api/organizer/events', () => HttpResponse.json([])),
      http.get('*/api/organizer/events/7', () => HttpResponse.json(managed())),
      http.put('*/api/organizer/events/7', async ({ request }) => HttpResponse.json({ ...managed(), name: ((await request.json()) as EventRequest).name })),
      http.post('*/api/auth/logout', () => new HttpResponse(null, { status: 204 })),
    )
    const app = renderApp('/organizador/eventos/7')
    await screen.findByLabelText('Nombre')
    return app
  }
  const leave = (user: UserEvent) => user.click(screen.getByRole('link', { name: 'Volver' }))

  it('asks first: staying keeps what was written, leaving goes', async () => {
    const { user, router } = await open()
    await user.type(screen.getByLabelText('Nombre'), ' II')

    await leave(user)
    await user.click(await screen.findByRole('button', { name: 'Seguir editando' }))
    expect(router.state.location.pathname).toBe('/organizador/eventos/7')
    expect(screen.getByLabelText('Nombre')).toHaveValue('Noches de Cámara II')

    await leave(user)
    await user.click(await screen.findByRole('button', { name: 'Salir sin guardar' }))
    await waitFor(() => expect(router.state.location.pathname).toBe('/organizador'))
  })

  it.each(['untouched', 'saved', 'changed and put back'])('does not ask when it is %s', async (how) => {
    const { user, router } = await open()
    const name = screen.getByLabelText('Nombre')
    if (how === 'saved') {
      await user.type(name, ' II')
      await user.click(screen.getByRole('button', { name: /^Guardar/ }))
      await screen.findByText('Guardado.')
    } else if (how !== 'untouched') {
      await user.type(name, 'x{Backspace}')
    }

    await leave(user)

    await waitFor(() => expect(router.state.location.pathname).toBe('/organizador'))
  })

  it('also asks before closing the tab, only with changes', async () => {
    const { user } = await open()
    const closing = () => { const e = new Event('beforeunload', { cancelable: true }); window.dispatchEvent(e); return e.defaultPrevented }
    expect(closing()).toBe(false)

    await user.type(screen.getByLabelText('Nombre'), ' II')

    expect(closing()).toBe(true)
  })

  it('signing out asks too, and staying keeps the session open', async () => {
    const { user, router } = await open()
    await user.type(screen.getByLabelText('Nombre'), ' II')
    await user.click(screen.getByRole('button', { name: /menú/i }))
    await user.click(await screen.findByRole('button', { name: 'Cerrar sesión', hidden: true }))

    await user.click(await screen.findByRole('button', { name: 'Seguir editando' }))

    expect(router.state.location.pathname).toBe('/organizador/eventos/7')
    expect(screen.getByLabelText('Nombre')).toHaveValue('Noches de Cámara II')
  })
})

describe('Rejecting an event', () => {
  it('can be cancelled with a button that says so', async () => {
    session(adminAccount)
    const detail = { ...managed({ status: 'IN_REVIEW' }), organizerEmail: 'o@tikka.test' }
    server.use(
      http.get('*/api/admin/events', () => HttpResponse.json([{ id: 7, name: detail.name, venueName: detail.venueName, startsAt: at(9999), organizerEmail: 'o@tikka.test' }])),
      http.get('*/api/admin/events/7', () => HttpResponse.json(detail)),
    )

    const { user } = renderApp('/admin')
    await user.click(await screen.findByRole('button', { name: /Noches de Cámara/ }))
    await user.click(await screen.findByRole('button', { name: 'Rechazar' }))

    expect(screen.getByRole('button', { name: 'Cancelar' })).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Mantener la reserva' })).not.toBeInTheDocument()
  })
})
