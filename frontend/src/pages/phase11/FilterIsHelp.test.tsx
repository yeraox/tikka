import { screen, waitFor, within } from '@testing-library/react'
import { http, HttpResponse } from 'msw'
import { beforeEach, describe, expect, it } from 'vitest'
import { anEvent, at, buyer, seat, session } from '../../test/fixtures'
import { renderApp } from '../../test/render'
import { server } from '../../test/server'

/** Phase 11, cases 104 to 108: what the buyer asks for is kept, and it recommends without deciding. */
const held = { id: 'r-1', eventId: 1, zoneId: 11, seatIds: [1], quantity: 1, expiresAt: at(8), extended: false, status: 'HELD' }
const row = [1, 2, 3, 4, 5].map((n) => seat(n, 'A', n))
let asked: URLSearchParams[]
let reserved: unknown[]

beforeEach(() => {
  sessionStorage.clear()
  asked = []
  reserved = []
  session(buyer)
  anEvent()
  server.use(
    http.get('*/api/events/1/recommendations', ({ request }) => {
      asked.push(new URL(request.url).searchParams)
      return HttpResponse.json([])
    }),
    http.get('*/api/events/1/zones/11/seats', () => HttpResponse.json(row)),
    http.post('*/api/events/1/reservations', async ({ request }) => {
      reserved.push(await request.json())
      return HttpResponse.json(held, { status: 201 })
    }),
    http.get('*/api/reservations/r-1', () => HttpResponse.json(held)),
    http.delete('*/api/reservations/r-1', () => new HttpResponse(null, { status: 204 })),
  )
})

const chips = () => within(screen.getByRole('list', { name: '¿Cómo quieres ir?' }))

async function askForThreeAccessible() {
  const app = renderApp('/eventos/1/preferencias')
  await app.user.click(await screen.findByRole('button', { name: 'Una entrada más' }))
  await app.user.click(screen.getByRole('checkbox', { name: /accesibles/ }))
  await app.user.click(screen.getByRole('button', { name: 'Ver asientos' }))
  await screen.findByText('3 entradas')
  return app
}

describe('What was asked for is kept (104)', () => {
  it('after releasing the reservation', async () => {
    const { user, router } = await askForThreeAccessible()
    await router.navigate('/reservas/r-1')
    await user.click(await screen.findByRole('button', { name: /Soltar|Liberar/ }))
    await user.click(within(await screen.findByRole('dialog')).getAllByRole('button').at(-1)!)

    await waitFor(() => expect(router.state.location.pathname).toBe('/eventos/1/plazas'))
    await waitFor(() => expect(chips().getByText('3 entradas')).toBeInTheDocument())
    expect(chips().getByText('Accesible')).toBeInTheDocument()
  })

  it('on any other way to the seats, which has nothing in its address', async () => {
    const { unmount } = await askForThreeAccessible()
    unmount()
    asked = []

    renderApp('/eventos/1/plazas')

    await waitFor(() => expect(asked.at(-1)?.get('quantity')).toBe('3'))
    expect(asked.at(-1)?.get('accessible')).toBe('true')
  })

  it('on going back to the preferences', async () => {
    const { user } = await askForThreeAccessible()

    await user.click(screen.getByRole('link', { name: 'Volver' }))

    expect(await screen.findByRole('spinbutton', { name: 'Número de entradas' })).toHaveValue(3)
    expect(screen.getByRole('checkbox', { name: /accesibles/ })).toBeChecked()
  })
})

describe('It is only for that event and that person (105)', () => {
  it('another event starts from scratch', async () => {
    const { router } = await askForThreeAccessible()
    anEvent({ id: 2 })
    server.use(http.get('*/api/events/2/recommendations', ({ request }) => {
      asked.push(new URL(request.url).searchParams)
      return HttpResponse.json([])
    }))
    asked = []

    await router.navigate('/eventos/2/plazas')

    await waitFor(() => expect(asked.at(-1)?.get('quantity')).toBe('2'))
  })

  it('another account starts from scratch', async () => {
    const { unmount } = await askForThreeAccessible()
    unmount()
    session({ ...buyer, id: 99, email: 'other@tikka.test' })
    asked = []

    renderApp('/eventos/1/plazas')

    await waitFor(() => expect(asked.at(-1)?.get('quantity')).toBe('2'))
  })
})

describe('The quantity is a suggestion (106, 107)', () => {
  const pick = async (user: ReturnType<typeof renderApp>['user'], ...numbers: number[]) => {
    for (const n of numbers) await user.click(await screen.findByRole('button', { name: `Platea, fila A, asiento ${n}, libre` }))
  }
  const open = async (address = '/eventos/1/plazas?cantidad=2') => {
    const app = renderApp(address)
    await app.user.click(await screen.findByRole('button', { name: /^Platea,.*libres/ }))
    return app
  }

  it('fewer seats than asked for can be reserved', async () => {
    const { user } = await open()
    await pick(user, 1)

    await user.click(screen.getByRole('button', { name: 'Reservar 1 asiento' }))

    await waitFor(() => expect(reserved).toEqual([expect.objectContaining({ seatIds: [1] })]))
  })

  it('and more, up to the limit of the event', async () => {
    const { user } = await open()
    await pick(user, 1, 2, 3, 4)

    await user.click(screen.getByRole('button', { name: 'Reservar 4 asientos' }))

    await waitFor(() => expect(reserved).toEqual([expect.objectContaining({ seatIds: [1, 2, 3, 4] })]))
  })

  it('at the limit, another seat takes the place of none and says why', async () => {
    const { user } = await open()
    await pick(user, 1, 2, 3, 4, 5)

    expect(screen.getByRole('alert')).toHaveTextContent('Has llegado al máximo de 4 entradas.')
    expect(screen.getByRole('button', { name: 'Reservar 4 asientos' })).toBeEnabled()
    expect(screen.getByRole('button', { name: 'Platea, fila A, asiento 5, libre' })).toBeInTheDocument()
  })
})

describe('In a general zone (108)', () => {
  it('the quantity changes right there, from one to the limit', async () => {
    const { user } = renderApp('/eventos/1/plazas?cantidad=2')
    await user.click(await screen.findByRole('button', { name: /^Pista,.*libres/ }))
    const quantity = await screen.findByRole('spinbutton', { name: 'Entradas' })
    expect(quantity).toHaveValue(2)

    await user.click(screen.getByRole('button', { name: 'Una entrada más' }))
    await user.click(screen.getByRole('button', { name: 'Una entrada más' }))
    expect(screen.getByRole('button', { name: 'Una entrada más' })).toBeDisabled()
    await user.click(screen.getByRole('button', { name: 'Reservar 4 entradas' }))

    await waitFor(() => expect(reserved).toEqual([expect.objectContaining({ quantity: 4 })]))
  })
})

describe('The account menu (109)', () => {
  it('is tied to its button by the browser, which opens and closes it', async () => {
    renderApp('/')
    const button = await screen.findByRole('button', { name: /menú/i })

    // Without that tie the browser closes it on press and the click opens it again.
    expect(button).toHaveAttribute('popovertarget', 'account-menu')
  })
})

describe('The catalogue (110)', () => {
  it('keeps the search and the filters on coming back from an event, and in its address', async () => {
    const card = (id: number, name: string, category: string) => ({ id, name, category, startsAt: at(9999), saleOpensAt: at(-10), saleClosesAt: at(60), venue: { id: 1, name: 'Sala' , type: 'CLUB' }, minPrice: 10, saleState: 'ON_SALE' })
    server.use(http.get('*/api/events', () => HttpResponse.json([card(1, 'Noche de jazz', 'MUSIC'), card(2, 'Derbi', 'SPORT')])))
    const { user, router } = renderApp('/eventos')
    await user.type(await screen.findByRole('searchbox'), 'noche')
    await waitFor(() => expect(router.state.location.search).toContain('noche'))
    await user.click(screen.getByRole('link', { name: /Noche de jazz/ }))
    await waitFor(() => expect(router.state.location.pathname).toBe('/eventos/1'))

    await router.navigate(-1)

    expect(await screen.findByRole('searchbox')).toHaveValue('noche')
    expect(screen.queryByRole('link', { name: /Derbi/ })).not.toBeInTheDocument()
  })
})
