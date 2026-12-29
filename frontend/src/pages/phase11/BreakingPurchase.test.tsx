import { act, screen, waitFor, within } from '@testing-library/react'
import { http, HttpResponse } from 'msw'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { anEvent, at, buyer, problem, seat, session } from '../../test/fixtures'
import { renderApp } from '../../test/render'
import { server } from '../../test/server'
import { FakeStream } from '../../test/stream'

const held = { id: 'r-1', eventId: 1, zoneId: 13, seatIds: [], quantity: 2, expiresAt: at(8), extended: false, status: 'HELD' }

function recommendations(list: unknown[] = []) {
  const asked: URLSearchParams[] = []
  server.use(http.get('*/api/events/1/recommendations', ({ request }) => {
    asked.push(new URL(request.url).searchParams)
    return HttpResponse.json(list)
  }))
  return asked
}

afterEach(() => vi.unstubAllGlobals())

describe('An address written by hand', () => {
  it.each([['2.5', '2'], ['Infinity', '2'], ['1e9', '4'], ['-3', '1'], ['abc', '2'], ['0', '2']])('cantidad=%s asks for %s tickets', async (written, quantity) => {
    session(buyer)
    anEvent()
    const asked = recommendations()

    renderApp(`/eventos/1/plazas?cantidad=${written}`)

    await waitFor(() => expect(asked[0]?.get('quantity')).toBe(quantity))
  })

  it.each(['-5', 'Infinity', 'abc', '0'])('presupuesto=%s is no budget at all', async (written) => {
    session(buyer)
    anEvent()
    const asked = recommendations()

    renderApp(`/eventos/1/plazas?cantidad=2&presupuesto=${written}`)

    await waitFor(() => expect(asked).toHaveLength(1))
    expect(asked[0].get('budget')).toBeNull()
  })
})

describe('The quantity field', () => {
  it('takes no decimals', async () => {
    session(buyer)
    anEvent()

    const { user } = renderApp('/eventos/1/preferencias')
    const field = await screen.findByRole('spinbutton', { name: /entradas/i })
    await user.tripleClick(field)
    await user.paste('2.5')

    expect(field).toHaveValue(2)
  })
})

describe('Many changes at once in the live map', () => {
  it('two messages before the page draws again both count', async () => {
    vi.stubGlobal('EventSource', FakeStream)
    session(buyer)
    anEvent()
    recommendations()
    server.use(http.get('*/api/events/1/zones/11/seats', () => HttpResponse.json([seat(1, 'A', 1), seat(2, 'A', 2)])))

    const { user } = renderApp('/eventos/1/plazas?cantidad=1')
    await user.click(await screen.findByRole('button', { name: /^Platea,.*libres/ }))
    await screen.findByRole('button', { name: 'Platea, fila A, asiento 1, libre' })
    act(() => {
      FakeStream.last!.say('seats', { zoneId: 11, status: 'HELD', seatIds: [1] })
      FakeStream.last!.say('seats', { zoneId: 11, status: 'HELD', seatIds: [2] })
    })

    expect(await screen.findByRole('button', { name: 'Platea, fila A, asiento 2, ocupado' })).toBeDisabled()
    expect(screen.getByRole('button', { name: 'Platea, fila A, asiento 1, ocupado' })).toBeDisabled()
  })

  it('a change that arrives while the seats load is not lost', async () => {
    vi.stubGlobal('EventSource', FakeStream)
    session(buyer)
    anEvent()
    recommendations()
    let answer = () => {}
    let asked = 0
    server.use(http.get('*/api/events/1/zones/11/seats', async () => {
      asked++
      if (asked > 1) return HttpResponse.json([seat(1, 'A', 1, 'HELD')])
      await new Promise<void>((resolve) => { answer = resolve })
      return HttpResponse.json([seat(1, 'A', 1)])
    }))

    const { user } = renderApp('/eventos/1/plazas?cantidad=1')
    await user.click(await screen.findByRole('button', { name: /^Platea,.*libres/ }))
    await waitFor(() => expect(asked).toBe(1))
    act(() => FakeStream.last!.say('seats', { zoneId: 11, status: 'HELD', seatIds: [1] }))
    answer()

    expect(await screen.findByRole('button', { name: 'Platea, fila A, asiento 1, ocupado' })).toBeDisabled()
  })

  it('when the server refuses the live connection, tries again by itself', async () => {
    vi.stubGlobal('EventSource', FakeStream)
    session(buyer)
    anEvent()
    recommendations()
    renderApp('/eventos/1/plazas?cantidad=1')
    await screen.findByRole('button', { name: /^Platea,.*libres/ })
    const before = FakeStream.opened

    act(() => FakeStream.last!.refuse())
    expect(await screen.findByText(/Sin conexión/)).toBeInTheDocument()

    await waitFor(() => expect(FakeStream.opened).toBe(before + 1), { timeout: 8000 })
    act(() => FakeStream.last!.say('ready'))
    await waitFor(() => expect(screen.queryByText(/Sin conexión/)).not.toBeInTheDocument())
  }, 15_000)
})

describe('Choosing seats', () => {
  it('the declaration made for one accessible seat is not kept for another', async () => {
    session(buyer)
    anEvent()
    recommendations()
    server.use(http.get('*/api/events/1/zones/11/seats', () => HttpResponse.json([
      seat(1, 'A', 1, 'FREE', { accessible: true }), seat(2, 'A', 2), seat(3, 'A', 3, 'FREE', { accessible: true })])))

    const { user } = renderApp('/eventos/1/plazas?cantidad=1')
    await user.click(await screen.findByRole('button', { name: /^Platea,.*libres/ }))
    await user.click(await screen.findByRole('button', { name: /asiento 1, libre/ }))
    await user.click(screen.getByRole('checkbox'))
    await user.click(screen.getByRole('button', { name: /asiento 2, libre/ }))
    await user.click(screen.getByRole('button', { name: /asiento 3, libre/ }))

    expect(screen.getByRole('checkbox')).not.toBeChecked()
    expect(screen.getByRole('button', { name: /^Reservar/ })).toBeDisabled()
  })

  it.each(['ALREADY_RESERVED_IN_EVENT', 'ALREADY_PURCHASED_IN_EVENT', 'TOO_MANY_ACTIVE_RESERVATIONS'])(
    'when another tab was faster (%s), leaves the map for the event, which says what to do', async (code) => {
      session(buyer)
      anEvent()
      recommendations()
      server.use(http.post('*/api/events/1/reservations', () => problem(409, code)))

      const { user, router } = renderApp('/eventos/1/plazas?cantidad=2')
      await user.click(await screen.findByRole('button', { name: /^Pista,.*libres/ }))
      await user.click(await screen.findByRole('button', { name: 'Reservar 2 entradas' }))

      await waitFor(() => expect(router.state.location.pathname).toBe('/eventos/1'))
      expect(await screen.findByText(/^Ya (tienes una compra a medias|has comprado en este evento\. Solo)/)).toBeInTheDocument()
    })
})

describe('Paying', () => {
  const reserved = () => {
    session(buyer)
    anEvent()
    server.use(http.get('*/api/reservations/r-1', () => HttpResponse.json(held)))
  }

  it('a card copied with spaces is taken whole', async () => {
    reserved()

    const { user } = renderApp('/reservas/r-1')
    await user.click(await screen.findByLabelText('Número de tarjeta'))
    await user.paste('4242 4242 4242 4242')

    expect(screen.getByLabelText('Número de tarjeta')).toHaveValue('4242424242424242')
    expect(screen.getByRole('button', { name: /^Pagar/ })).toBeEnabled()
  })

  it('if the answer to the payment is lost, shows the payment on course instead of the form', async () => {
    reserved()
    let charged = false
    server.use(
      http.post('*/api/reservations/r-1/orders', () => { charged = true; return HttpResponse.error() }),
      http.get('*/api/reservations/r-1', () => HttpResponse.json(charged ? { ...held, status: 'PAYING', expiresAt: null } : held)),
    )

    const { user } = renderApp('/reservas/r-1')
    await user.type(await screen.findByLabelText('Número de tarjeta'), '4242424242424242')
    await user.click(screen.getByRole('button', { name: /^Pagar/ }))

    expect(await screen.findByText(/Procesando tu pago/)).toBeInTheDocument()
    expect(screen.queryByLabelText('Número de tarjeta')).not.toBeInTheDocument()
  })

  it('pressing Enter twice pays once', async () => {
    reserved()
    let payments = 0
    server.use(http.post('*/api/reservations/r-1/orders', async () => {
      payments++
      await new Promise((resolve) => setTimeout(resolve, 100))
      return problem(409, 'CARD_LIMIT_EXCEEDED')
    }))

    const { user } = renderApp('/reservas/r-1')
    await user.type(await screen.findByLabelText('Número de tarjeta'), '4242424242424242{Enter}{Enter}{Enter}')

    expect(await screen.findByText(/Esta tarjeta ya llega/)).toBeInTheDocument()
    expect(payments).toBe(1)
  })

  it('after reloading while it is being paid, the end leads to the tickets', async () => {
    session(buyer)
    anEvent()
    let paid = false
    server.use(http.get('*/api/reservations/r-1', () => (paid
      ? problem(404, 'RESERVATION_NOT_FOUND') : HttpResponse.json({ ...held, status: 'PAYING', expiresAt: null }))))

    renderApp('/reservas/r-1')
    await screen.findByText(/Procesando tu pago/)
    paid = true

    const main = within(await screen.findByRole('main'))
    expect(await main.findByText(/Esta reserva ya no existe/)).toBeInTheDocument()
    expect(main.getByRole('link', { name: 'Ver mis entradas' })).toHaveAttribute('href', '/entradas')
  })
})
