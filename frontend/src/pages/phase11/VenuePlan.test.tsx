import { screen, within } from '@testing-library/react'
import { http, HttpResponse } from 'msw'
import { describe, expect, it } from 'vitest'
import { anEvent, buyer, seat, session } from '../../test/fixtures'
import { renderApp } from '../../test/render'
import { server } from '../../test/server'

function noRecommendations() {
  server.use(http.get('*/api/events/1/recommendations', () => HttpResponse.json([])))
}

function plateaSeats() {
  server.use(http.get('*/api/events/1/zones/11/seats', () =>
    HttpResponse.json([seat(611, 'F', 11, 'SOLD'), seat(612, 'F', 12), seat(613, 'F', 13)])))
}

describe('Venue plan (case 14)', () => {
  it('tapping a zone on the plan opens its seats, and you can go back to the plan', async () => {
    session(buyer)
    anEvent({}, { 11: [120, 60], 12: [80, 0], 13: [200, 150] })
    noRecommendations()
    plateaSeats()

    const { user } = renderApp('/eventos/1/plazas?cantidad=2')
    const plan = await screen.findByRole('group', { name: 'Plano de Teatro Alameda' })
    expect(within(plan).getByRole('button', { name: /Anfiteatro.*agotada/ })).toBeDisabled()
    await user.click(within(plan).getByRole('button', { name: /Platea.*60 libres/ }))

    expect(await screen.findByRole('button', { name: 'Platea, fila F, asiento 12, libre' })).toBeInTheDocument()
    await user.click(screen.getByRole('button', { name: 'Volver al plano' }))
    expect(await screen.findByRole('group', { name: 'Plano de Teatro Alameda' })).toBeInTheDocument()
  })

  it('the list view offers the same zones and works with the keyboard', async () => {
    session(buyer)
    anEvent({}, { 11: [120, 60], 12: [80, 0], 13: [200, 150] })
    noRecommendations()
    plateaSeats()

    const { user } = renderApp('/eventos/1/plazas?cantidad=2')
    await user.click(await screen.findByRole('radio', { name: 'Lista' }))
    const list = screen.getByRole('list', { name: 'Zonas' })
    expect(within(list).getAllByRole('button')).toHaveLength(3)
    within(list).getByRole('button', { name: /Platea/ }).focus()
    await user.keyboard('{Enter}')

    expect(await screen.findByRole('button', { name: 'Platea, fila F, asiento 12, libre' })).toBeInTheDocument()
  })
})

describe('Recommended seats on the map (case 15)', () => {
  it('the recommended seats are marked on the map and announced as recommended', async () => {
    session(buyer)
    anEvent()
    plateaSeats()
    server.use(http.get('*/api/events/1/recommendations', () => HttpResponse.json([{ zoneId: 11, zoneName: 'Platea', quantity: 2,
      pricePerPlace: '58.00', total: '116.00', score: 1, seats: [{ id: 612, row: 'F', number: 12 }, { id: 613, row: 'F', number: 13 }] }])))

    const { user } = renderApp('/eventos/1/plazas?cantidad=2')
    await user.click(await screen.findByRole('button', { name: 'Ver dónde están' }))

    expect(await screen.findByRole('button', { name: 'Platea, fila F, asiento 12, recomendado' })).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Platea, fila F, asiento 13, recomendado' })).toBeInTheDocument()
  })
})
