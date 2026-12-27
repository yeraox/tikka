import { WARNING_SECONDS, type Countdown } from '../lib/countdown'

/** The remaining time drawn as length, with a tick where the two-minute warning starts. */
export function Fader({ left, windowSeconds, compact }: { left: Countdown; windowSeconds: number; compact?: boolean }) {
  return (
    <div className={`fader ${compact ? 'fader--compact' : ''} ${left.warning ? 'fader--warning' : ''}`} aria-hidden="true">
      <span className="fader__fill" style={{ width: `${left.fraction * 100}%` }} />
      {!compact && <span className="fader__tick" style={{ left: `${(WARNING_SECONDS / windowSeconds) * 100}%` }} />}
    </div>
  )
}
