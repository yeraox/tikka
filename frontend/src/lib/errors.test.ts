import { describe, expect, it } from 'vitest'
import { errorMessage } from './errors'

describe('errorMessage', () => {
  it('explains a known API code in Spanish', () => {
    expect(errorMessage('SEATS_UNAVAILABLE', 'es')).toBe('Alguien ha sido más rápido: esas plazas ya no están libres.')
  })

  it('explains the same code in English', () => {
    expect(errorMessage('SEATS_UNAVAILABLE', 'en')).toBe('Someone was faster: those places are no longer free.')
  })

  it('falls back to a generic message for a code it does not know', () => {
    expect(errorMessage('SOMETHING_NEW', 'es')).toBe('Algo ha fallado. Inténtalo otra vez.')
  })

  it.each(['TOO_MANY_ACTIVE_RESERVATIONS', 'ALREADY_RESERVED_IN_EVENT', 'ALREADY_PURCHASED_IN_EVENT', 'ZONE_FULL', 'CHECKOUT_EXPIRED', 'SALE_CLOSED'])(
    'says what happened with every reason the API gives not to reserve: %s', (code) => {
      expect(errorMessage(code, 'es')).not.toBe('Algo ha fallado. Inténtalo otra vez.')
      expect(errorMessage(code, 'en')).not.toBe('Something went wrong. Try again.')
    })
})
