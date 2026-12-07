import type { ReactNode } from 'react'
import { Navigate, useLocation } from 'react-router'
import { useAuth } from './useAuth'

/**
 * Guards the signed-in part of the app (ADR-0011). While a stored session is being checked it shows
 * a short message; when signed out it sends the user to /login and remembers where they wanted to
 * go, so sign-in can bring them back.
 */
export function RequireAuth({ children }: { children: ReactNode }) {
  const { status } = useAuth()
  const location = useLocation()
  if (status === 'checking') {
    return <p className="p-8 text-slate-400">Checking your session…</p>
  }
  if (status === 'signedOut') {
    return <Navigate to="/login" replace state={{ from: location }} />
  }
  return children
}
