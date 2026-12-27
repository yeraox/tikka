import type { CSSProperties, ElementType, ReactNode } from 'react'

/**
 * An admission-ticket card: notches on both edges at the perforation. `vertical` puts the
 * perforation as a vertical line `at` pixels from the left; `horizontal`, `at` pixels from the top.
 */
export function TicketShape({
  as: Tag = 'div', orientation = 'vertical', at = 72, muted, className, children, ...rest
}: {
  as?: ElementType
  orientation?: 'vertical' | 'horizontal'
  at?: number
  muted?: boolean
  className?: string
  children: ReactNode
  [key: string]: unknown
}) {
  return (
    <Tag
      className={`ticket ticket--${orientation} ${muted ? 'ticket--muted' : ''} ${className ?? ''}`}
      style={{ '--cut': `${at}px` } as CSSProperties}
      {...rest}
    >
      <span className="ticket__body">{children}</span>
    </Tag>
  )
}
