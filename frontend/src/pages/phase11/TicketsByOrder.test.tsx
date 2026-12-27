import { screen, within } from '@testing-library/react'
import { http, HttpResponse } from 'msw'
import { describe, expect, it } from 'vitest'
import { buyer, session } from '../../test/fixtures'
import { renderApp } from '../../test/render'
import { server } from '../../test/server'

const ticket = (code: string, orderId: string, row: string, number: number) =>
  ({ code, orderId, eventId: 1, eventName: 'Noches de Cámara', startsAt: '2027-02-13T20:00:00Z', zoneName: 'Platea', row, number })

describe('My tickets grouped by purchase (case 16)', () => {
  it('two tickets bought together are shown in the same block', async () => {
    session(buyer)
    server.use(http.get('*/api/tickets', () => HttpResponse.json([
      ticket('TKK-A1', 'o-1', 'F', 12), ticket('TKK-A2', 'o-1', 'F', 13), ticket('TKK-B1', 'o-2', 'K', 3),
    ])))

    renderApp('/entradas')

    const purchases = await screen.findAllByRole('article', { name: /Noches de Cámara/ })
    expect(purchases).toHaveLength(2)
    expect(within(purchases[0]).getByText('TKK-A1')).toBeInTheDocument()
    expect(within(purchases[0]).getByText('TKK-A2')).toBeInTheDocument()
    expect(within(purchases[0]).getByText('2 entradas · fila F · asientos 12–13')).toBeInTheDocument()
    expect(within(purchases[1]).getByText('TKK-B1')).toBeInTheDocument()
  })
})
