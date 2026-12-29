import { expect, it } from 'vitest'
import { sectionsLabel } from './zones'

it('names the sections of a stand together, with the ones in a row as a range', () => {
  expect(sectionsLabel(['Grada Baja 101', 'Grada Baja 106', 'Grada Baja 107', 'Grada Baja 108', 'Grada Baja 112'])).toBe('Grada Baja 101, 106–108, 112')
  expect(sectionsLabel(['Pista'])).toBe('Pista')
  expect(sectionsLabel(['Platea 4'])).toBe('Platea 4')
})
