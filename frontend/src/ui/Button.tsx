import type { ButtonHTMLAttributes, ReactNode } from 'react'

type Variant = 'solid' | 'outline' | 'ghost'
type Size = 'sm' | 'md'

interface ButtonProps extends ButtonHTMLAttributes<HTMLButtonElement> {
  variant?: Variant
  size?: Size
  children: ReactNode
}

const VARIANTS: Record<Variant, string> = {
  solid: 'border-ink bg-ink text-paper hover:border-accent hover:bg-accent',
  outline: 'border-ink bg-paper text-ink hover:bg-ink hover:text-paper',
  ghost: 'border-transparent bg-transparent text-muted hover:text-ink',
}

const SIZES: Record<Size, string> = {
  sm: 'px-2 py-1 text-[10px] uppercase tracking-[0.12em]',
  md: 'px-5 py-2.5 text-[13px]',
}

/** Square, flat button; hover and focus are colour changes only. */
export function Button({
  variant = 'solid',
  size = 'md',
  className = '',
  type = 'button',
  children,
  ...rest
}: ButtonProps) {
  return (
    <button
      type={type}
      className={`inline-flex items-center justify-center gap-2 border font-medium transition-colors disabled:cursor-not-allowed disabled:opacity-40 disabled:hover:border-ink disabled:hover:bg-ink disabled:hover:text-paper ${VARIANTS[variant]} ${SIZES[size]} ${className}`}
      {...rest}
    >
      {children}
    </button>
  )
}
