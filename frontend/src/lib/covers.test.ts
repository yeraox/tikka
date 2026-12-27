import { describe, expect, it } from 'vitest'
import { coverFor } from './covers'

describe('coverFor', () => {
  it('gives each category its own cover', () => {
    expect(coverFor('MUSIC')).toMatch(/musica/)
    expect(coverFor('THEATRE')).toMatch(/teatro/)
    expect(coverFor('DANCE')).toMatch(/danza/)
    expect(coverFor('SPORT')).toMatch(/deporte/)
  })

  it('uses the general cover for OTHER, a missing category or an unknown one', () => {
    expect(coverFor('OTHER')).toMatch(/otros/)
    expect(coverFor(undefined)).toMatch(/otros/)
    expect(coverFor('CIRCUS')).toMatch(/otros/)
  })
})
