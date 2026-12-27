import type { ReactNode } from 'react'

/** The round brass number plate: rows, seats, sectors, codes and countdown figures. */
export function Plate({ children, size = 'md', label }: { children?: ReactNode; size?: 'dot' | 'sm' | 'md' | 'lg'; label?: string }) {
  return (
    <span className={`plate plate--${size}`} aria-label={label} role={label ? 'img' : undefined}>
      {children}
    </span>
  )
}
