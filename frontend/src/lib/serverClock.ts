/**
 * How far the server's clock is from this device's, in milliseconds. Deadlines (reservation, purchase session,
 * opening of a sale) are server times: with the device's clock three minutes off, ten minutes would show as seven.
 */
let offset = 0

/** Learns the difference from the Date header of an answer. The header has whole seconds, so it is right to about one. */
export function learnServerTime(header: string | null, receivedAt = Date.now()) {
  const server = header ? Date.parse(header) : NaN
  if (Number.isNaN(server)) return
  const measured = server + 500 - receivedAt
  // Each measure is off by up to half a second, plus the network: small changes are noise.
  if (Math.abs(measured - offset) > 1000) offset = measured
}

/** Milliseconds to add to this device's clock to get the server's. */
export const clockOffset = () => offset

export const resetServerClock = () => { offset = 0 }
