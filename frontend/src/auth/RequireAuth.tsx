import type { ReactNode } from 'react'
import { Navigate, useLocation } from 'react-router'
import { useAuth } from './useAuth'

/**
 * Guards the signed-in part of the app (ADR-0011). While a stored session is being checked it shows
 * a short message; when signed out it sends the user to /login and remembers where they wanted to
 * go, so sign-in can bring them back. When the server cannot be reached to check a stored session,
 * it says so and offers a retry instead of sending the user to sign in again (U14).
 */
export function RequireAuth({ children }: { children: ReactNode }) {
  const { status, retry } = useAuth()
  const location = useLocation()
  if (status === 'checking') {
    return <p className="p-8 text-slate-400">Checking your session…</p>
  }
  if (status === 'unavailable') {
    return (
      <div role="alert" className="space-y-3 p-8">
        <p className="text-slate-200">Can't reach the TradePilot server right now.</p>
        <p className="text-sm text-slate-400">
          You are still signed in and nothing was changed. This usually means the server is
          restarting.
        </p>
        <button
          type="button"
          onClick={retry}
          className="rounded-md bg-sky-600 px-4 py-1.5 text-sm font-semibold text-white hover:bg-sky-500"
        >
          Try again
        </button>
      </div>
    )
  }
  if (status === 'signedOut') {
    return <Navigate to="/login" replace state={{ from: location }} />
  }
  return children
}
