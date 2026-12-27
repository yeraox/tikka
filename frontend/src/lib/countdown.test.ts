import { describe, expect, it } from 'vitest'
import { countdown, opensIn } from './countdown'

const now = Date.parse('2027-02-13T20:00:00Z')

describe('countdown', () => {
  it('shows minutes and seconds left and the share of the window that remains', () => {
    const left = countdown('2027-02-13T20:07:42Z', now, 600)
    expect(left.label).toBe('07:42')
    expect(left.fraction).toBeCloseTo(462 / 600)
    expect(left.warning).toBe(false)
    expect(left.done).toBe(false)
  })

  it('warns when two minutes or less are left', () => {
    expect(countdown('2027-02-13T20:02:00Z', now, 600).warning).toBe(true)
    expect(countdown('2027-02-13T20:02:01Z', now, 600).warning).toBe(false)
  })

  it('stops at zero once the time is over', () => {
    const left = countdown('2027-02-13T19:59:00Z', now, 600)
    expect(left.label).toBe('00:00')
    expect(left.fraction).toBe(0)
    expect(left.done).toBe(true)
  })
})

describe('opensIn', () => {
  it('splits the time until the sale opens into hours, minutes and seconds', () => {
    expect(opensIn('2027-02-13T22:14:05Z', now)).toEqual({ hours: '02', minutes: '14', seconds: '05', open: false })
  })

  it('says the sale is open once the moment has passed', () => {
    expect(opensIn('2027-02-13T19:00:00Z', now).open).toBe(true)
  })
})
