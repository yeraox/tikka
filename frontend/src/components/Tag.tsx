import type { ReactNode } from 'react'
import { Icon, type IconName } from './Icon'

export type Tone = 'teal' | 'brass' | 'muted' | 'indigo' | 'error' | 'brand'

/** A status: always an icon plus text, never colour alone. */
export function Tag({ tone, icon, children }: { tone: Tone; icon: IconName; children: ReactNode }) {
  return (
    <span className={`tag tag--${tone}`}>
      <Icon name={icon} size={14} />
      {children}
    </span>
  )
}
