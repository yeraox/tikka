export const WARNING_SECONDS = 120

export interface Countdown {
  /** Whole seconds left, never negative. */
  seconds: number
  /** "07:42" */
  label: string
  /** Share of the window still left, from 1 to 0, drawn as the length of the fader. */
  fraction: number
  /** Two minutes or less left. */
  warning: boolean
  done: boolean
}

const pad = (n: number) => String(n).padStart(2, '0')

export function countdown(expiresAt: string, now: number, windowSeconds: number): Countdown {
  // Never above the window: a second of difference between clocks would show 10:01.
  const seconds = Math.min(windowSeconds, Math.max(0, Math.ceil((Date.parse(expiresAt) - now) / 1000)))
  return {
    seconds,
    label: `${pad(Math.floor(seconds / 60))}:${pad(seconds % 60)}`,
    fraction: Math.min(1, seconds / windowSeconds),
    warning: seconds > 0 && seconds <= WARNING_SECONDS,
    done: seconds === 0,
  }
}

export interface OpensIn {
  /** Whole days, absent under one day: then the hours are enough. */
  days?: string
  hours: string
  minutes: string
  seconds: string
  open: boolean
}

/** Time until the sale opens, split for the number plates of the event page. */
export function opensIn(saleOpensAt: string, now: number): OpensIn {
  const total = Math.max(0, Math.ceil((Date.parse(saleOpensAt) - now) / 1000))
  return {
    days: total >= 86_400 ? String(Math.floor(total / 86_400)) : undefined,
    hours: pad(Math.floor((total % 86_400) / 3600)),
    minutes: pad(Math.floor((total % 3600) / 60)),
    seconds: pad(total % 60),
    open: total === 0,
  }
}

/** The date of a purchase is changed up to 48 hours before the old one and the new one, as in the backend. */
export const canChangeDate = (startsAt: string, now: number) => Date.parse(startsAt) - now > 48 * 3_600_000
