import { render, screen, waitFor, within } from '@testing-library/react'
import { http, HttpResponse } from 'msw'
import { describe, expect, it } from 'vitest'
import { SeatGlyph } from '../../features/seats/SeatGlyph'
import { planFor, stageSideOf, turnOf, type Plan } from '../../lib/venuePlans'
import { fromVenueInput, toVenueInput } from '../../lib/venueTime'
import { adminAccount, at, session } from '../../test/fixtures'
import { managed, organizing } from '../../test/manage'
import { renderApp } from '../../test/render'
import { server } from '../../test/server'

const DAY = 60 * 24
const day = (days: number, time: string) => `${toVenueInput(at(DAY * days)).slice(0, 10)}T${time}`
const calendar = (sales: [string, string][] = []) => server.use(http.get('*/api/organizer/calendar', () => HttpResponse.json({
  sales: sales.map(([from, to]) => ({ startsAt: fromVenueInput(from), endsAt: fromVenueInput(to) })), venue: [],
})))

describe('A seat looks at the stage (case 164)', () => {
  it('seen from above, its back is on the side away from the stage', () => {
    const { container } = render(<SeatGlyph look="free" />)
    const top = (part: string) => Number(container.querySelector(`[data-part="${part}"]`)!.getAttribute('y'))

    // The stage is drawn above the rows, and the whole map turns together.
    expect(top('back')).toBeGreaterThan(top('cushion'))
  })
})

describe('Rows along their stand (case 165)', () => {
  const arena = planFor('ARENA', ['Grada Baja 103'], true, 'MUSIC')

  it('the stands at the sides look straight across the floor, and the one at the end to the stage', () => {
    expect(turnOf(arena, 'Grada Baja 103')).toBe(-90)
    expect(turnOf(arena, 'Grada Baja 111')).toBe(90)
    expect(turnOf(arena, 'Grada Baja 107')).toBe(0)
  })

  it('the stage is where it is: to the right of who sits on the right stand, to the left on the other', () => {
    expect(stageSideOf(arena, 'Grada Baja 103')).toBeGreaterThan(0.3)
    expect(stageSideOf(arena, 'Grada Baja 111')).toBeLessThan(-0.3)
    expect(stageSideOf(arena, 'Grada Baja 107')).toBeCloseTo(0, 1)
  })

  it('in a round arena everybody has the floor in front', () => {
    const round = planFor('ROUND_ARENA', ['Grada Baja 1'], true)
    for (const { name } of round.sections) expect(stageSideOf(round, name)).toBeCloseTo(0, 1)
  })
})

describe('The stadium lying down (case 166)', () => {
  it('is the one of the phone turned, not its reflection', () => {
    /** Whether going from 101 to 102 turns clockwise around the pitch. */
    const clockwise = (plan: Plan) => {
      const from = (name: string) => {
        const [x, y] = plan.sections.find((s) => s.name === name)!.label
        return [x - plan.width / 2, y - plan.height / 2]
      }
      const [a, b] = [from('Grada Baja 101'), from('Grada Baja 102')]
      return a[0] * b[1] - a[1] * b[0] > 0
    }
    const names = ['Grada Baja 101']

    expect(clockwise(planFor('STADIUM', names, true, 'SPORT'))).toBe(true)
    expect(clockwise(planFor('STADIUM', names, false, 'SPORT'))).toBe(true)
  })
})

describe('Own calendar for the closing and to open again (cases 167 and 168)', () => {
  const closed = () => managed({ startsAt: fromVenueInput(day(30, '20:00')), saleOpensAt: at(-DAY), saleClosesAt: at(-DAY + 120), sales: { sold: 12, capacity: 100, revenue: '696.00' } })

  it('opening again shows the taken hours off, and proposes the closing', async () => {
    organizing([closed()])
    calendar([[day(4, '20:30'), day(4, '22:00')]])
    const { user } = renderApp('/organizador/eventos/7')
    const form = within(await screen.findByRole('form', { name: 'Volver a abrir la venta' }))

    await user.click(form.getByRole('button', { name: 'Elegir en el calendario: Nueva apertura' }))
    // The calendar opens on today.
    const target = new Intl.DateTimeFormat('es-ES', { timeZone: 'UTC', weekday: 'long', day: 'numeric', month: 'long' }).format(new Date(`${day(4, '00:00')}Z`))
    if (day(4, '00:00').slice(0, 7) !== day(0, '00:00').slice(0, 7)) await user.click(form.getByRole('button', { name: 'Mes siguiente' }))
    await user.click(form.getByRole('button', { name: target }))
    const hours = within(form.getByRole('group', { name: 'Horas' }))
    await waitFor(() => expect(hours.getByRole('button', { name: '21:00, ocupada' })).toBeDisabled())
    await user.click(hours.getByRole('button', { name: '19:00' }))

    expect(form.getByLabelText('Nueva apertura')).toHaveValue(day(4, '19:00'))
    expect(form.getByLabelText('Nuevo cierre')).toHaveValue(day(4, '20:00'))
  })

  it('the closing only leaves the hours that go with its opening', async () => {
    organizing([managed({ status: 'DRAFT', startsAt: fromVenueInput(day(30, '20:00')), saleOpensAt: fromVenueInput(day(4, '10:00')), saleClosesAt: fromVenueInput(day(4, '12:00')) })])
    calendar()
    const { user } = renderApp('/organizador/eventos/7')

    await user.click(await screen.findByRole('button', { name: 'Elegir en el calendario: Cierre de venta' }))
    const hours = within(await screen.findByRole('group', { name: 'Horas' }))
    await waitFor(() => expect(hours.getByRole('button', { name: '11:30' })).toBeEnabled())

    expect(hours.getAllByRole('button').filter((b) => !(b as HTMLButtonElement).disabled).map((b) => b.textContent)).toEqual(['10:30', '11:00', '11:30', '12:00'])
    await user.click(hours.getByRole('button', { name: '11:30' }))
    expect(screen.getByLabelText('Cierre de venta')).toHaveValue(day(4, '11:30'))
    expect(screen.getByLabelText('Apertura de venta')).toHaveValue(day(4, '10:00'))
  })
})

describe('What the administrator finds (cases 169 and 170)', () => {
  const row = (id: number, name: string) => ({ id, name, organizerEmail: 'ana@tikka.test', venueName: 'Teatro Alameda', startsAt: at(DAY * 30), saleOpensAt: at(DAY), saleClosesAt: at(DAY + 120), status: 'IN_REVIEW' })

  it('the first event of the queue is already open, and today has no takings', async () => {
    session(adminAccount)
    server.use(
      http.get('*/api/admin/events', () => HttpResponse.json([row(7, 'Noches de Cámara'), row(8, 'Gala')])),
      http.get('*/api/admin/summary', () => HttpResponse.json({ inReview: 2, outOfTime: 0, changes: 0, saleNow: null, nextSale: null, soldToday: 34 })),
      http.get('*/api/admin/events/7', () => HttpResponse.json({ ...managed({ status: 'IN_REVIEW' }), organizerEmail: 'ana@tikka.test', history: [] })),
    )
    renderApp('/admin')

    expect(await screen.findByRole('heading', { level: 2, name: 'Noches de Cámara' })).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Aprobar' })).toBeInTheDocument()
    expect(within(await screen.findByRole('region', { name: 'Hoy' })).getByText('34')).toBeInTheDocument()
    expect(screen.queryByText('Ingresos')).not.toBeInTheDocument()
  })

  it('the organizer still sees them', async () => {
    organizing([managed({ sales: { sold: 12, capacity: 100, revenue: '696.00' } })])
    renderApp('/organizador')

    expect((await screen.findAllByText(/696,00/)).length).toBeGreaterThan(0)
  })
})
