import { screen } from '@testing-library/react'
import { http, HttpResponse } from 'msw'
import { describe, expect, it } from 'vitest'
import { session } from '../test/fixtures'
import { renderApp } from '../test/render'
import { server } from '../test/server'

describe('Language and theme (case 15)', () => {
  it('switching to English changes the texts and the page language', async () => {
    session(null)
    server.use(http.get('*/api/events', () => HttpResponse.json([])))

    const { user } = renderApp('/eventos')
    await user.click(await screen.findByRole('button', { name: 'Menú de cuenta' }))
    await user.click(await screen.findByRole('radio', { name: 'EN' }))

    expect(await screen.findByRole('heading', { level: 1, name: 'Events' })).toBeInTheDocument()
    expect(document.documentElement.lang).toBe('en')
  })

  it('the chosen theme applies and is remembered', async () => {
    session(null)
    server.use(http.get('*/api/events', () => HttpResponse.json([])))

    const first = renderApp('/')
    await first.user.click(await screen.findByRole('button', { name: 'Menú de cuenta' }))
    await first.user.click(await screen.findByRole('radio', { name: 'Oscuro' }))
    expect(document.documentElement.dataset.theme).toBe('dark')
    first.unmount()

    const second = renderApp('/')
    await second.user.click(await screen.findByRole('button', { name: 'Menú de cuenta' }))
    expect(await screen.findByRole('radio', { name: 'Oscuro' })).toBeChecked()
  })
})
