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
})
