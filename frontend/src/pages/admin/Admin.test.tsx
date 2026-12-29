import { screen, waitFor } from '@testing-library/react'
import { http, HttpResponse } from 'msw'
import { describe, expect, it } from 'vitest'
import { adminAccount, at, session } from '../../test/fixtures'
import { renderApp } from '../../test/render'
import { server } from '../../test/server'

const summary = { id: 7, name: 'Noches de Cámara', organizerEmail: 'organizer@tikka.test', venueName: 'Teatro Alameda', startsAt: at(60 * 24 * 30), saleOpensAt: at(60 * 24 * 20), saleClosesAt: at(60 * 24 * 21), status: 'IN_REVIEW' }
const detail = (id = 7, name = 'Noches de Cámara') => ({
  id, name, organizerEmail: 'organizer@tikka.test', venueId: 5, venueName: 'Teatro Alameda', status: 'IN_REVIEW',
  startsAt: at(60 * 24 * 30), saleOpensAt: at(60 * 24 * 20), saleClosesAt: at(60 * 24 * 21), purchaseLimit: 4, rejectionReason: null,
  zones: [{ zoneId: 11, zoneName: 'Platea', type: 'SEATED', price: '58.00', capacity: null }],
})

function queue() {
  server.use(
    http.get('*/api/admin/events', () => HttpResponse.json([summary])),
    http.get('*/api/admin/events/7', () => HttpResponse.json(detail())),
    http.get('*/api/admin/events/8', () => HttpResponse.json(detail(8, 'Final Liga de Pádel'))),
  )
}

describe('Admin (case 17)', () => {
  it('approves an event of the queue', async () => {
    session(adminAccount)
    queue()
    server.use(http.post('*/api/admin/events/7/approve', () => HttpResponse.json({ ...detail(), status: 'APPROVED' })))

    const { user } = renderApp('/admin')
    await user.click(await screen.findByRole('button', { name: /Noches de Cámara/ }))
    await user.click(await screen.findByRole('button', { name: 'Aprobar' }))

    expect(await screen.findByText('Evento aprobado.')).toBeInTheDocument()
  })

  it('rejecting needs a reason of at most 500 characters', async () => {
    session(adminAccount)
    queue()
    let reason: unknown
    server.use(http.post('*/api/admin/events/7/reject', async ({ request }) => {
      reason = await request.json()
      return HttpResponse.json({ ...detail(), status: 'REJECTED' })
    }))

    const { user } = renderApp('/admin')
    await user.click(await screen.findByRole('button', { name: /Noches de Cámara/ }))
    await user.click(await screen.findByRole('button', { name: 'Rechazar' }))
    const confirm = await screen.findByRole('button', { name: 'Rechazar evento' })
    expect(confirm).toBeDisabled()
    const box = screen.getByLabelText('Motivo (obligatorio)')
    expect(box).toHaveAttribute('maxLength', '500')
    await user.type(box, 'La apertura coincide con otro evento.')
    await user.click(confirm)

    await waitFor(() => expect(reason).toEqual({ reason: 'La apertura coincide con otro evento.' }))
    expect(await screen.findByText('Evento rechazado.')).toBeInTheDocument()
  })

  it('names the event whose sale is less than 30 minutes apart', async () => {
    session(adminAccount)
    queue()
    server.use(http.post('*/api/admin/events/7/approve', () =>
      HttpResponse.json({ status: 409, code: 'SALE_OPENING_TOO_CLOSE', conflictingEventId: 8 }, { status: 409 })))

    const { user } = renderApp('/admin')
    await user.click(await screen.findByRole('button', { name: /Noches de Cámara/ }))
    await user.click(await screen.findByRole('button', { name: 'Aprobar' }))

    expect(await screen.findByText(/la de «Final Liga de Pádel» o está a menos de 30 minutos/)).toBeInTheDocument()
  })

  it('granting the organizer role explains an unknown account and an administrator', async () => {
    session(adminAccount)
    let call = 0
    server.use(http.post('*/api/admin/organizers', () => {
      call += 1
      return call === 1
        ? HttpResponse.json({ status: 404, code: 'ACCOUNT_NOT_FOUND' }, { status: 404 })
        : HttpResponse.json({ status: 409, code: 'CANNOT_CHANGE_ADMIN' }, { status: 409 })
    }))

    const { user } = renderApp('/admin/organizadores')
    const email = await screen.findByLabelText('Correo de la cuenta')
    await user.type(email, 'nadie@tikka.test')
    await user.click(screen.getByRole('button', { name: 'Conceder rol de organizador' }))
    expect(await screen.findByText('No encontramos ninguna cuenta con ese correo.')).toBeInTheDocument()

    await user.clear(email)
    await user.type(email, 'admin@tikka.test')
    await user.click(screen.getByRole('button', { name: 'Conceder rol de organizador' }))
    expect(await screen.findByText('Esa cuenta es de administrador y no se puede cambiar.')).toBeInTheDocument()
  })
})
