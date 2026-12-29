import { screen, within } from '@testing-library/react'
import { http, HttpResponse } from 'msw'
import { describe, expect, it } from 'vitest'
import type { VenueType } from '../../api/types'
import { hitArea, planFor } from '../../lib/venuePlans'
import { anEvent, buyer, session } from '../../test/fixtures'
import { renderApp } from '../../test/render'
import { server } from '../../test/server'

const numbered = (name: string, from: number, to: number) =>
  Array.from({ length: to - from + 1 }, (_, i) => `${name} ${from + i}`)
const match = [...numbered('Grada Baja', 101, 112), ...numbered('Grada Alta', 201, 216)]

/** Zones of each demo venue: the same names DemoDataTests checks in the backend. */
const demo: [VenueType, string[]][] = [
  ['STADIUM', match],
  ['STADIUM', [...numbered('Grada Baja', 101, 112), 'Césped']],
  ['ARENA', [...numbered('Grada Baja', 101, 113), ...numbered('Grada Alta', 201, 217), 'Pista']],
  ['ARENA', [...numbered('Grada Baja', 101, 113), 'Pista']],
  ['THEATRE', [...numbered('Platea Delantera', 1, 3), ...numbered('Platea Trasera', 4, 8), ...numbered('Anfiteatro', 9, 14), ...numbered('Galería', 15, 21)]],
  ['CLUB', [...numbered('Balcón', 1, 11), 'Pista']],
  ['FESTIVAL', ['VIP', 'General', 'Familias']],
  ['ROUND_ARENA', [...numbered('Grada Baja', 1, 12), ...numbered('Grada Alta', 13, 30)]],
]

describe('Every demo venue has its own plan (case 27)', () => {
  it.each(demo)('%s with %j', (type, names) => {
    for (const narrow of [true, false]) {
      const plan = planFor(type, names, narrow)
      expect(plan.kind).toBe(type)
      expect(plan.sections.map((s) => s.name)).toEqual(expect.arrayContaining(names))
      for (const [x, y] of plan.sections.flatMap((s) => s.points)) {
        expect(x).toBeGreaterThanOrEqual(0)
        expect(x).toBeLessThanOrEqual(plan.width)
        expect(y).toBeGreaterThanOrEqual(0)
        expect(y).toBeLessThanOrEqual(plan.height)
      }
    }
  })
})

function theMatch(availability: Record<number, [number, number]>) {
  session(buyer)
  anEvent({
    category: 'SPORT',
    venue: { id: 3, name: 'Estadio Municipal', type: 'STADIUM' },
    zones: match.map((name, i) => ({ id: 300 + i, name, type: 'SEATED', price: 55 })),
  }, availability)
  server.use(http.get('*/api/events/1/recommendations', () => HttpResponse.json([])))
}

describe('Stadium plan', () => {
  it('every section says its free seats; a sold out one says 0 and cannot be chosen (case 28)', async () => {
    theMatch({ 300: [96, 38], 301: [96, 0] })

    renderApp('/eventos/1/plazas?cantidad=2')
    const plan = await screen.findByRole('group', { name: 'Plano de Estadio Municipal' })

    expect(within(plan).getAllByRole('button')).toHaveLength(28)
    expect(within(plan).getByRole('button', { name: /^Grada Baja 101,.*38 libres/ })).toBeEnabled()
    expect(within(plan).getByText('38')).toBeInTheDocument()
    expect(within(plan).getByRole('button', { name: /^Grada Baja 102,.*agotada/ })).toBeDisabled()
    expect(within(plan).getByText('0')).toBeInTheDocument()
  })

  it('shows the pitch in the middle, not a stage (case 29)', async () => {
    theMatch({})

    renderApp('/eventos/1/plazas?cantidad=2')
    const plan = await screen.findByRole('group', { name: 'Plano de Estadio Municipal' })

    expect(within(plan).getByText('Campo')).toBeInTheDocument()
    expect(within(plan).queryByText('Escenario')).not.toBeInTheDocument()
  })

  it('the event page sums up the sections of each ring instead of listing the 28', async () => {
    theMatch({})

    renderApp('/eventos/1')
    const list = await screen.findByRole('list', { name: 'Zonas y precios' })

    expect(within(list).getAllByRole('listitem')).toHaveLength(2)
    expect(within(list).getByText('Grada Baja')).toBeInTheDocument()
    expect(within(list).getByText(/12 secciones/)).toBeInTheDocument()
  })
})

describe('Pressing a section', () => {
  it.each(demo)('the middle of each button is inside its section, for voice control and screen readers: %s with %j', (type, names) => {
    for (const narrow of [true, false]) {
      const plan = planFor(type, names, narrow)
      for (const section of plan.sections) {
        const { left, top, width, height } = hitArea(plan, section.points)
        const middle = [((left + width / 2) / 100) * plan.width, ((top + height / 2) / 100) * plan.height]
        expect(inside(middle, section.points), section.name).toBe(true)
      }
    }
  })
})

describe('Sections do not step on each other (case 54)', () => {
  it.each(demo)('%s with %j', (type, names) => {
    for (const narrow of [true, false]) {
      const { sections } = planFor(type, names, narrow)
      for (const section of sections) {
        expect(inside(section.label, section.points), `number of ${section.name}`).toBe(true)
        for (const other of sections) {
          if (other === section) continue
          const invading = section.points.some((point) => inside(point, other.points))
          expect(invading, `${section.name} over ${other.name}`).toBe(false)
        }
      }
    }
  })
})

describe('What is in the middle of each venue', () => {
  const middleOf = async (type: VenueType, names: string[]) => {
    session(buyer)
    anEvent({
      venue: { id: 3, name: 'Recinto', type },
      zones: names.map((name, i) => ({ id: 300 + i, name, type: 'GENERAL', price: 55 })),
    })
    server.use(http.get('*/api/events/1/recommendations', () => HttpResponse.json([])))
    renderApp('/eventos/1/plazas?cantidad=2')
    return within(await screen.findByRole('group', { name: 'Plano de Recinto' }))
  }

  it('a festival has a stage, and bars that cannot be chosen (case 52)', async () => {
    const plan = await middleOf('FESTIVAL', ['VIP', 'General', 'Familias'])

    expect(plan.getByText('Escenario')).toBeInTheDocument()
    expect(plan.getByText('Barras y aseos')).toBeInTheDocument()
    expect(plan.getAllByRole('button')).toHaveLength(3)
  })

  it('a round arena has its ring, without a stage (case 53)', async () => {
    const plan = await middleOf('ROUND_ARENA', demo.at(-1)![1])

    expect(plan.getByText('Pista')).toBeInTheDocument()
    expect(plan.queryByText('Escenario')).not.toBeInTheDocument()
    expect(plan.getAllByRole('button')).toHaveLength(30)
  })
})

/** Ray casting: a point is inside when a line from it crosses the outline an odd number of times. */
function inside([x, y]: number[], points: [number, number][]): boolean {
  let odd = false
  points.forEach(([x1, y1], i) => {
    const [x2, y2] = points.at(i - 1)!
    if (y1 > y !== y2 > y && x < ((x2 - x1) * (y - y1)) / (y2 - y1) + x1) odd = !odd
  })
  return odd
}
