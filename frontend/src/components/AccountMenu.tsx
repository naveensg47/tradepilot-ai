import { useEffect, useRef, useState } from 'react'
import { Link } from 'react-router'

/**
 * The account button at the end of the top bar (ADR-0123): the first letter of the email, opening
 * a small menu with the full address, the security settings and Sign out. Closes on Escape, on a
 * click outside and after a choice.
 */
export function AccountMenu({
  email,
  securityPage,
  onSignOut,
}: {
  email: string
  /** Security settings inside the open broker account, so the link does not leave it. */
  securityPage: string
  onSignOut: () => void
}) {
  const [open, setOpen] = useState(false)
  const root = useRef<HTMLDivElement>(null)
  const button = useRef<HTMLButtonElement>(null)
  useEffect(() => {
    if (!open) {
      return
    }
    const outside = (e: PointerEvent) => {
      if (!root.current?.contains(e.target as Node)) {
        setOpen(false)
      }
    }
    document.addEventListener('pointerdown', outside)
    return () => document.removeEventListener('pointerdown', outside)
  }, [open])
  return (
    <div
      ref={root}
      className="account-menu relative hidden sm:block"
      onKeyDown={(e) => {
        if (e.key === 'Escape' && open) {
          setOpen(false)
          button.current?.focus()
        }
      }}
    >
      <button
        ref={button}
        type="button"
        aria-label="Account"
        aria-expanded={open}
        aria-controls="account-panel"
        title={email}
        onClick={() => setOpen(!open)}
        className="grid size-9 place-items-center rounded-full border border-slate-700 bg-slate-800 text-sm font-semibold text-slate-200 uppercase hover:border-slate-500"
      >
        {email.charAt(0) || '?'}
      </button>
      {open && (
        <div
          id="account-panel"
          className="absolute top-full right-0 z-40 mt-2 w-60 rounded-xl border border-slate-700 bg-slate-900 p-1.5 text-sm shadow-xl shadow-black/40"
        >
          <p className="px-3 py-2 text-xs break-all text-slate-400">
            Signed in as
            <span className="mt-0.5 block text-sm text-slate-100">{email}</span>
          </p>
          <Link
            to={securityPage}
            onClick={() => setOpen(false)}
            className="block rounded-lg px-3 py-2 text-slate-200 hover:bg-slate-800"
          >
            Security settings
          </Link>
          <button
            type="button"
            onClick={onSignOut}
            className="block w-full rounded-lg px-3 py-2 text-left text-slate-200 hover:bg-slate-800"
          >
            Sign out
          </button>
        </div>
      )}
    </div>
  )
}
