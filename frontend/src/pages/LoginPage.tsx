import { useState, type FormEvent } from 'react'
import { Navigate, useLocation, useNavigate, type Location } from 'react-router'
import { LoginError, type LoginFailure } from '../api/authApi'
import { useAuth } from '../auth/useAuth'

/** What the page says for each failure. The wording never reveals whether the email exists. */
const MESSAGES: Record<LoginFailure, string> = {
  invalid: 'Email or password is not right.',
  locked: 'Too many failed attempts. Wait a few minutes and try again.',
  unavailable: 'Cannot reach the server. Is the backend running?',
}

/**
 * Sign-in page (/login). There is no app shell before sign-in. After success the user goes back to
 * the page they first asked for, or to Markets.
 */
export function LoginPage() {
  const { status, signIn } = useAuth()
  const navigate = useNavigate()
  const location = useLocation()
  const from = (location.state as { from?: Location } | null)?.from
  const target = from ? `${from.pathname}${from.search}` : '/markets'
  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)

  if (status === 'signedIn') {
    return <Navigate to={target} replace />
  }

  /** Submits the form and maps failures to a message. */
  async function onSubmit(event: FormEvent) {
    event.preventDefault()
    setBusy(true)
    setError(null)
    try {
      await signIn(email.trim(), password)
      navigate(target, { replace: true })
    } catch (e) {
      setError(MESSAGES[e instanceof LoginError ? e.reason : 'unavailable'])
    } finally {
      setBusy(false)
    }
  }

  return (
    <div className="flex min-h-screen items-center justify-center px-4">
      <form
        onSubmit={onSubmit}
        className="w-full max-w-sm space-y-4 rounded-xl border border-slate-800 bg-slate-900/60 p-6"
      >
        <div>
          <h1 className="text-xl font-bold">TradePilot AI</h1>
          <p className="text-sm text-slate-400">Sign in to continue</p>
        </div>
        <label className="block text-sm">
          <span className="text-slate-300">Email</span>
          <input
            type="email"
            autoComplete="username"
            required
            value={email}
            onChange={(e) => setEmail(e.target.value)}
            className="mt-1 w-full rounded-md border border-slate-700 bg-slate-950 px-3 py-2"
          />
        </label>
        <label className="block text-sm">
          <span className="text-slate-300">Password</span>
          <input
            type="password"
            autoComplete="current-password"
            required
            value={password}
            onChange={(e) => setPassword(e.target.value)}
            className="mt-1 w-full rounded-md border border-slate-700 bg-slate-950 px-3 py-2"
          />
        </label>
        {error && (
          <p role="alert" className="text-sm text-rose-300">
            {error}
          </p>
        )}
        <button
          type="submit"
          disabled={busy}
          className="w-full rounded-md bg-sky-600 px-3 py-2 font-medium hover:bg-sky-500 disabled:opacity-60"
        >
          {busy ? 'Signing in…' : 'Sign in'}
        </button>
      </form>
    </div>
  )
}
