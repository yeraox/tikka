import type { ButtonHTMLAttributes, ReactNode } from 'react'
import { Link, type LinkProps } from 'react-router'

type Variant = 'primary' | 'secondary' | 'quiet' | 'danger'

interface Common {
  variant?: Variant
  size?: 'md' | 'sm'
  block?: boolean
  children: ReactNode
}

function classes({ variant = 'primary', size = 'md', block }: Omit<Common, 'children'>, extra?: string) {
  return ['btn', `btn--${variant}`, size === 'sm' && 'btn--sm', block && 'btn--block', extra].filter(Boolean).join(' ')
}

export function Button({ variant, size, block, className, type = 'button', ...rest }: Common & ButtonHTMLAttributes<HTMLButtonElement>) {
  return <button type={type} className={classes({ variant, size, block }, className)} {...rest} />
}

export function ButtonLink({ variant, size, block, className, ...rest }: Common & LinkProps) {
  return <Link className={classes({ variant, size, block }, className)} {...rest} />
}
