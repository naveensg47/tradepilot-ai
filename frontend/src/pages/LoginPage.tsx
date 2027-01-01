import { useState, type FormEvent } from 'react'
import { Navigate, useLocation, useNavigate, type Location } from 'react-router'
import { LoginError, type CodeChallenge, type LoginFailure } from '../api/authApi'
import { useAuth } from '../auth/useAuth'

/** What the page says for each failure. The wording never reveals whether the email exists. */
const MESSAGES: Record<LoginFailure, string> = {
  invalid: 'Email or password is not right.',
  locked: 'Too many failed attempts. Wait a few minutes and try again.',
  unavailable: 'Cannot reach the server. Is the backend running?',
  wrongCode: 'That code is not right. Type the newest code from your app.',
  expired: 'This sign-in timed out. Type your password again.',
}

/**
 * Sign-in page (/login). There is no app shell before sign-in. After success the user chooses a
 * broker account (ADR-0196), which also links back to the page they first asked for. The panic page
 * is the exception: in an emergency it opens at once.
 */
export function LoginPage() {
  const { status, signIn, completeSignIn } = useAuth()
  const navigate = useNavigate()
  const location = useLocation()
  const from = (location.state as { from?: Location } | null)?.from
  const target = from?.pathname === '/panic' ? '/panic' : '/accounts'
  const state = { from }
  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)
  const [challenge, setChallenge] = useState<CodeChallenge | null>(null)
  const [code, setCode] = useState('')

  if (status === 'signedIn') {
    return <Navigate to={target} replace state={state} />
  }

  /** Submits the password and maps failures to a message; may move on to the code step. */
  async function onSubmit(event: FormEvent) {
    event.preventDefault()
    setBusy(true)
    setError(null)
    try {
      const needsCode = await signIn(email.trim(), password)
      if (needsCode) {
        setChallenge(needsCode)
        setCode('')
      } else {
        navigate(target, { replace: true, state })
      }
    } catch (e) {
      setError(MESSAGES[e instanceof LoginError ? e.reason : 'unavailable'])
    } finally {
      setBusy(false)
    }
  }

  /** Submits the authenticator code; a timed-out step goes back to the password. */
  async function onSubmitCode(event: FormEvent) {
    event.preventDefault()
    if (!challenge) {
      return
    }
    setBusy(true)
    setError(null)
    try {
      await completeSignIn(challenge.challenge, code)
      navigate(target, { replace: true, state })
    } catch (e) {
      const reason = e instanceof LoginError ? e.reason : 'unavailable'
      setError(MESSAGES[reason])
      if (reason === 'expired' || reason === 'locked') {
        setChallenge(null)
        setPassword('')
      }
    } finally {
      setBusy(false)
    }
  }

  if (challenge) {
    return (
      <div className="login-screen flex min-h-screen items-center justify-center px-4">
        <form onSubmit={onSubmitCode} className="surface w-full max-w-[400px] space-y-5 p-7">
          <div>
            <img className="mb-5" alt="" src="/favicon.svg" width="44" height="44" />
            <h1 className="text-2xl font-bold">Enter your code</h1>
            <p className="text-sm text-slate-400">
              Open your authenticator app and type the 6-digit code for TradePilot.
            </p>
          </div>
          <label className="block text-sm">
            <span className="text-slate-300">Code</span>
            <input
              inputMode="numeric"
              autoComplete="one-time-code"
              autoFocus
              required
              maxLength={16}
              value={code}
              onChange={(e) => setCode(e.target.value)}
              className="mt-1 w-full rounded-md border border-slate-700 bg-slate-950 px-3 py-2 text-center font-code text-2xl tracking-[0.4em]"
            />
          </label>
          <p className="text-xs text-slate-500">
            Lost your phone? Type one of your recovery codes instead (like k7pm-x3dq).
          </p>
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
            {busy ? 'Checking…' : 'Sign in'}
          </button>
          <button
            type="button"
            onClick={() => {
              setChallenge(null)
              setError(null)
            }}
            className="w-full text-sm text-slate-400 hover:text-slate-200"
          >
            Back
          </button>
        </form>
      </div>
    )
  }

  return (
    <div className="login-screen flex min-h-screen items-center justify-center px-4">
      <form onSubmit={onSubmit} className="surface w-full max-w-[400px] space-y-5 p-7">
        <div>
          <img className="mb-5" alt="" src="/favicon.svg" width="44" height="44" />
          <h1 className="text-2xl font-bold">TradePilot AI</h1>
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
