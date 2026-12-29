import { useId } from 'react'
import { Icon } from './Icon'

/** A quantity with big minus and plus buttons; the number field stays editable for keyboards. */
export function Stepper({ label, value, min, max, onChange, lessLabel, moreLabel, hint }: {
  label: string; value: number; min: number; max: number; onChange: (value: number) => void
  lessLabel: string; moreLabel: string; hint?: string
}) {
  const id = useId()
  const clamp = (n: number) => Math.min(max, Math.max(min, Math.floor(n)))
  return (
    <div className="stepper">
      <label htmlFor={id} className="stepper__label">{label}</label>
      <div className="stepper__controls">
        <button type="button" className="stepper__btn" aria-label={lessLabel} disabled={value <= min} onClick={() => onChange(clamp(value - 1))}>
          <Icon name="minus" />
        </button>
        <input id={id} className="stepper__value" type="number" inputMode="numeric" min={min} max={max} value={value}
          aria-describedby={hint ? `${id}-hint` : undefined}
          onChange={(e) => onChange(clamp(Number(e.target.value) || min))} />
        <button type="button" className="stepper__btn" aria-label={moreLabel} disabled={value >= max} onClick={() => onChange(clamp(value + 1))}>
          <Icon name="plus" />
        </button>
      </div>
      {hint && <p id={`${id}-hint`} className="hint">{hint}</p>}
    </div>
  )
}
