import { screen, within } from '@testing-library/react'
import { http, HttpResponse } from 'msw'
import { describe, expect, it } from 'vitest'
import { anEvent, at, card, catalogList, eventDetail, session } from '../test/fixtures'
import { renderApp } from '../test/render'
import { server } from '../test/server'

/** The catalogue now comes in one request (phase 11): each card says its venue, lowest price and sale state. */
function catalog(events: ReturnType<typeof eventDetail>[], soldOut: number[] = []) {
  catalogList(events.map((e) => card({
    id: e.id, name: e.name, startsAt: e.startsAt, saleOpensAt: e.saleOpensAt, category: e.category, venue: e.venue,
    saleState: soldOut.includes(e.id as number) ? 'SOLD_OUT' : new Date(e.saleOpensAt as string) > new Date() ? 'NOT_YET' : 'ON_SALE',
  })))
}

describe('Catalog (case 6)', () => {
  it('shows each event with its state: on sale, opening soon or sold out', async () => {
    session(null)
    const onSale = anEvent({ id: 1, name: 'Noches de Cámara' })
    const soon = anEvent({ id: 2, name: 'Final Liga de Pádel', saleOpensAt: at(134.5) })
    const soldOut = anEvent({ id: 3, name: 'Ópera: La Traviata' }, { 11: [100, 0], 12: [80, 0], 13: [200, 0] })
    catalog([onSale, soon, soldOut], [3])

    renderApp('/eventos')

    const first = await screen.findByRole('link', { name: /Noches de Cámara/ })
    expect(within(first).getByText('En venta')).toBeInTheDocument()
    expect(within(first).getByText(/desde 28,00/)).toBeInTheDocument()
    expect(within(first).getByText(/Teatro Alameda/)).toBeInTheDocument()
    expect(within(await screen.findByRole('link', { name: /Final Liga de Pádel/ })).getByText('Abre en 2 h 14 min')).toBeInTheDocument()
    expect(within(await screen.findByRole('link', { name: /La Traviata/ })).getByText('Agotado')).toBeInTheDocument()
  })

  it('says so when there are no events', async () => {
    session(null)
    catalog([])

    renderApp('/eventos')

    expect(await screen.findByText('No hay eventos a la venta ahora mismo.')).toBeInTheDocument()
  })

  it('shows an error with a way to try again, and retrying loads the events', async () => {
    session(null)
    let calls = 0
    const event = anEvent()
    server.use(
      http.get('*/api/events', () => {
        calls += 1
        return calls === 1
          ? HttpResponse.json({ status: 500, code: 'GENERIC' }, { status: 500 })
          : HttpResponse.json([card({ id: event.id, name: event.name })])
      }),
    )

    const { user } = renderApp('/eventos')
    await user.click(await screen.findByRole('button', { name: 'Reintentar' }))

    expect(await screen.findByRole('link', { name: /Noches de Cámara/ })).toBeInTheDocument()
  })
})
