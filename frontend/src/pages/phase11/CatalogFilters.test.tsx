import { screen, within } from '@testing-library/react'
import { describe, expect, it } from 'vitest'
import { card, catalogList, session } from '../../test/fixtures'
import { renderApp } from '../../test/render'

const events = [
  card({ id: 1, name: 'Derbi de la ciudad', category: 'SPORT', venue: { id: 1, name: 'Estadio Municipal', type: 'STADIUM' } }),
  card({ id: 2, name: 'Noches de verano', category: 'MUSIC', venue: { id: 2, name: 'Pabellón Norte', type: 'ARENA' } }),
  card({ id: 3, name: 'Noche de jazz', category: 'MUSIC', venue: { id: 3, name: 'Sala Faro', type: 'CLUB' } }),
]

describe('Catalogue filters (case 12)', () => {
  it('filtering by category shows only the events of that kind', async () => {
    session(null)
    catalogList(events)

    const { user } = renderApp('/eventos')
    await user.click(await screen.findByRole('button', { name: 'Música' }))

    const list = screen.getByRole('list', { name: 'Eventos' })
    expect(within(list).getAllByRole('link')).toHaveLength(2)
    expect(within(list).queryByRole('link', { name: /Derbi/ })).not.toBeInTheDocument()
  })

  it('filtering by kind of venue as well narrows it down', async () => {
    session(null)
    catalogList(events)

    const { user } = renderApp('/eventos')
    await user.click(await screen.findByRole('button', { name: 'Música' }))
    await user.click(screen.getByRole('button', { name: 'Filtros' }))
    await user.click(screen.getByRole('button', { name: 'Salas' }))

    const list = screen.getByRole('list', { name: 'Eventos' })
    expect(within(list).getAllByRole('link')).toHaveLength(1)
    expect(within(list).getByRole('link', { name: /Noche de jazz/ })).toBeInTheDocument()
  })

  it('when nothing fits, says so and offers to clear the filters', async () => {
    session(null)
    catalogList(events)

    const { user } = renderApp('/eventos')
    await user.click(await screen.findByRole('button', { name: 'Deporte' }))
    await user.click(screen.getByRole('button', { name: 'Filtros' }))
    await user.click(screen.getByRole('button', { name: 'Salas' }))

    expect(screen.getByText('Ningún evento encaja con estos filtros.')).toBeInTheDocument()
    await user.click(screen.getByRole('button', { name: 'Quitar filtros' }))
    expect(within(screen.getByRole('list', { name: 'Eventos' })).getAllByRole('link')).toHaveLength(3)
  })
})
