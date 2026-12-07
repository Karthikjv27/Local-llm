import type { InputHTMLAttributes } from 'react'

/** Hairline-bordered input; the red border is its focus state. */
export function TextInput({ className = '', ...rest }: InputHTMLAttributes<HTMLInputElement>) {
  return (
    <input
      {...rest}
      className={`w-full border border-rule bg-paper px-3 py-2 text-[13px] text-ink transition-colors placeholder:text-muted/70 hover:border-muted/60 focus:border-accent focus:outline-none ${className}`}
    />
  )
}
