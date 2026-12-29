import { screen, waitFor, within } from '@testing-library/react'
import { http, HttpResponse } from 'msw'
import { beforeEach, describe, expect, it } from 'vitest'
import { adminAccount, at, eventDetail, problem, session } from '../../test/fixtures'
import { managed } from '../../test/manage'
import { renderApp } from '../../test/render'
import { server } from '../../test/server'

const DAY = 60 * 24

const row = (overrides: Record<string, unknown> = {}) => ({
  id: 7, name: 'Noches de Cámara', organizerEmail: 'ana@tikka.test', venueName: 'Teatro Alameda', startsAt: at(DAY * 30),
  saleOpensAt: at(DAY), saleClosesAt: at(DAY + 120), status: 'IN_REVIEW', ...overrides,
})
const summary = (overrides: Record<string, unknown> = {}) => ({
  inReview: 2, outOfTime: 1, changes: 1, saleNow: { id: 4, name: 'Final de Liga', opensAt: at(-10), closesAt: at(100), sold: 120, capacity: 400 },
  nextSale: { id: 5, name: 'Jardín de las luces', opensAt: at(DAY), closesAt: at(DAY + 120), sold: 0, capacity: 90 },
  soldToday: 34, revenueToday: '1020.00', ...overrides,
})

function queues(byStatus: Record<string, unknown[]>, changes: unknown[] = []) {
  server.use(
    http.get('*/api/admin/events', ({ request }) => HttpResponse.json(byStatus[new URL(request.url).searchParams.get('status') ?? ''] ?? [])),
    http.get('*/api/admin/changes', () => HttpResponse.json(changes)),
    http.get('*/api/admin/summary', () => HttpResponse.json(summary())),
  )
}

const detail = (overrides: Record<string, unknown> = {}) => ({ ...managed(overrides), organizerEmail: 'ana@tikka.test', history: [], ...overrides })

beforeEach(() => session(adminAccount))

describe('Panel of the administrator (case 147)', () => {
  it('says what is waiting, what is on sale and how today goes', async () => {
    queues({})
    renderApp('/admin')

    const panel = within(await screen.findByRole('region', { name: 'Hoy' }))
    expect(panel.getByText('Final de Liga')).toBeInTheDocument()
    expect(panel.getByText('120 de 400')).toBeInTheDocument()
    expect(panel.getByText('Jardín de las luces')).toBeInTheDocument()
    expect(panel.getByText('34')).toBeInTheDocument()
    expect(panel.getByText(/1\.?020,00/)).toBeInTheDocument()
    expect(panel.getByText(/1 se ha quedado sin tiempo/)).toBeInTheDocument()
  })
})

describe('Events by status and history (cases 145 and 146)', () => {
  it('changes the list with the status, and keeps it in the address', async () => {
    queues({ IN_REVIEW: [row()], REJECTED: [row({ id: 9, name: 'Sin permiso', status: 'REJECTED' })] })
    const { user, router } = renderApp('/admin')
    await screen.findByRole('button', { name: /Noches de Cámara/ })

    await user.click(screen.getByRole('radio', { name: 'Rechazado' }))

    expect(await screen.findByRole('button', { name: /Sin permiso/ })).toBeInTheDocument()
    expect(router.state.location.search).toBe('?estado=REJECTED')
  })

  it('a decided event is read, with its history, and cannot be decided again', async () => {
    queues({ REJECTED: [row({ status: 'REJECTED' })] })
    server.use(http.get('*/api/admin/events/7', () => HttpResponse.json(detail({ status: 'REJECTED', history: [
      { action: 'SUBMITTED', reason: null, by: 'ana@tikka.test', at: at(-90) }, { action: 'REJECTED', reason: 'Precio mal', by: 'admin@tikka.test', at: at(-60) }] }))))
    const { user } = renderApp('/admin?estado=REJECTED')

    await user.click(await screen.findByRole('button', { name: /Noches de Cámara/ }))
    const history = within(await screen.findByRole('list', { name: 'Historial' }))

    expect(history.getAllByRole('listitem')).toHaveLength(2)
    expect(history.getByText(/Precio mal/)).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Aprobar' })).not.toBeInTheDocument()
  })

  it('the preview is the page that buyers will see', async () => {
    queues({ IN_REVIEW: [row()] })
    server.use(
      http.get('*/api/admin/events/7', () => HttpResponse.json(detail({ status: 'IN_REVIEW' }))),
      http.get('*/api/admin/events/7/preview', () => HttpResponse.json(eventDetail({ id: 7, saleOpensAt: at(DAY), saleClosesAt: at(DAY + 120) }))),
    )
    const { user } = renderApp('/admin')
    await user.click(await screen.findByRole('button', { name: /Noches de Cámara/ }))
    await user.click(await screen.findByRole('link', { name: 'Ver como comprador' }))

    expect(await screen.findByText(/Vista previa/)).toBeInTheDocument()
    expect(screen.getByRole('heading', { name: 'Noches de Cámara' })).toBeInTheDocument()
    expect(screen.getByRole('list', { name: 'Zonas y precios' })).toBeInTheDocument()
  })
})

describe('Requests of changes (case 142)', () => {
  const change = { reason: 'Se retrasa el tren', name: 'Noches de Cámara', starts: [at(DAY * 40)], prices: { 11: 40 }, status: 'PENDING', answer: null, askedAt: at(-5) }

  it('shows before and after with the reason, and accepts them', async () => {
    queues({}, [row({ status: 'APPROVED' })])
    server.use(
      http.get('*/api/admin/events/7', () => HttpResponse.json(detail({ change }))),
      http.post('*/api/admin/events/7/changes/accept', () => HttpResponse.json(detail())),
    )
    const { user } = renderApp('/admin?estado=CHANGES')
    await user.click(await screen.findByRole('button', { name: /Noches de Cámara/ }))

    const asked = within(await screen.findByRole('region', { name: 'Cambios pendientes de respuesta' }))
    expect(asked.getByText(/Se retrasa el tren/)).toBeInTheDocument()
    expect(asked.getByText('58,00 €')).toBeInTheDocument()
    expect(asked.getByText('40,00 €')).toBeInTheDocument()
    await user.click(screen.getByRole('button', { name: 'Aceptar los cambios' }))

    expect(await screen.findByText('Cambios aceptados.')).toBeInTheDocument()
  })

  it('names the event that takes the venue', async () => {
    queues({}, [row({ status: 'APPROVED' })])
    server.use(
      http.get('*/api/admin/events/7', () => HttpResponse.json(detail({ change }))),
      http.get('*/api/admin/events/9', () => HttpResponse.json(detail({ id: 9, name: 'Gala de Danza' }))),
      http.post('*/api/admin/events/7/changes/accept', () => HttpResponse.json({ status: 409, code: 'VENUE_BUSY', conflictingEventId: 9 }, { status: 409 })),
    )
    const { user } = renderApp('/admin?estado=CHANGES')
    await user.click(await screen.findByRole('button', { name: /Noches de Cámara/ }))
    await user.click(await screen.findByRole('button', { name: 'Aceptar los cambios' }))

    expect(await screen.findByText(/recinto.*«Gala de Danza»/)).toBeInTheDocument()
  })
})

describe('Organizers and system (cases 148 and 149)', () => {
  it('lists the organizers with their events and last access', async () => {
    server.use(http.get('*/api/admin/organizers', () => HttpResponse.json([
      { id: 1, email: 'ana@tikka.test', displayName: 'Ana', lastSeenAt: at(-60), events: { APPROVED: 3, DRAFT: 1 } },
      { id: 2, email: 'leo@tikka.test', displayName: null, lastSeenAt: null, events: {} }])))
    renderApp('/admin/organizadores')

    const table = within(await screen.findByRole('table', { name: 'Organizadores' }))
    const ana = within(table.getByRole('row', { name: /ana@tikka.test/ }))
    expect(ana.getByText(/3 Aprobado/)).toBeInTheDocument()
    expect(within(table.getByRole('row', { name: /leo@tikka.test/ })).getByText('Nunca')).toBeInTheDocument()
  })

  it('shows services, payments and rules, and which one is broken', async () => {
    server.use(http.get('*/api/admin/system', () => HttpResponse.json({
      checkedAt: at(0), services: [{ name: 'PostgreSQL', up: true, millis: 2 }, { name: 'Redis', up: false, millis: 2000 }],
      payments: { inProgress: 1, unanswered: 2, declinedToday: 3, refundedToday: 4 },
      invariants: [{ rule: 'SEAT_SOLD_ONCE', broken: 0 }, { rule: 'ZONE_WITHIN_CAPACITY', broken: 5 }],
    })))
    renderApp('/admin/sistema')

    expect(await screen.findByText('Redis')).toBeInTheDocument()
    expect(screen.getByText('No responde')).toBeInTheDocument()
    const rules = within(screen.getByRole('list', { name: 'Reglas que nunca se pueden romper' }))
    expect(rules.getByText('Se cumple')).toBeInTheDocument()
    expect(rules.getByText('5 casos la rompen')).toBeInTheDocument()
  })

  it('without an answer says that the check could not be made', async () => {
    server.use(http.get('*/api/admin/system', () => problem(503, 'GENERIC')))
    renderApp('/admin/sistema')

    await waitFor(() => expect(screen.getByRole('alert')).toHaveTextContent('Puede que Redis o PostgreSQL no respondan'))
  })
})
