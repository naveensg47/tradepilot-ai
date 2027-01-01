import type { ReactNode } from 'react'

/** An amber line for something the trader should know before reading the numbers. */
export function Notice({ children }: { children: ReactNode }) {
  return <p className="rounded-lg bg-amber-500/10 p-3 text-sm text-amber-200">{children}</p>
}

/** The red line shown when an answer could not be loaded and there is no older one to show. */
export function LoadError({ what }: { what: string }) {
  return (
    <p role="alert" className="text-sm text-rose-300">
      Could not load {what}. It tries again by itself.
    </p>
  )
}
