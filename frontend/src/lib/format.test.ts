import { describe, expect, it } from 'vitest'
import { formatEventDate, formatPrice } from './format'

describe('formatPrice', () => {
  it('writes euros the Spanish way in Spanish', () => {
    expect(formatPrice('58.00', 'es')).toBe('58,00\u00a0€')
  })

  it('writes euros the English way in English', () => {
    expect(formatPrice(116, 'en')).toBe('€116.00')
  })
})

describe('formatEventDate', () => {
  it('shows weekday, day, month and time in Madrid time', () => {
    expect(formatEventDate('2027-02-13T20:00:00Z', 'es')).toBe('sáb 13 feb · 21:00')
  })

  it('shows the same moment in English', () => {
    expect(formatEventDate('2027-02-13T20:00:00Z', 'en')).toBe('Sat 13 Feb · 21:00')
  })
})
