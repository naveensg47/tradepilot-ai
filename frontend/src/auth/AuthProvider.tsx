import { useCallback, useEffect, useMemo, useState, type ReactNode } from 'react'
import {
  fetchMe,
  isCodeChallenge,
  login,
  loginWithCode,
  logout,
  type CurrentUser,
  type TokenResponse,
} from '../api/authApi'
import { AuthContext, type AuthStatus } from './authContext'
import { session as defaultSession, type Session } from './session'

/** Props of {@link AuthProvider}. */
interface AuthProviderProps {
  children: ReactNode
  /** Session to use; tests pass their own. */
  session?: Session
}

/**
 * Owns the signed-in user for the whole app.
 *
 * On start it tries to resume a session from the stored refresh token (a reload stays signed in).
 * Whenever the session is cleared, for example because a refresh was refused, it switches to
 * signed out, and the protected routes send the user to the sign-in page.
 */
export function AuthProvider({ children, session = defaultSession }: AuthProviderProps) {
  const [user, setUser] = useState<CurrentUser | null>(null)
  const [status, setStatus] = useState<AuthStatus>(() =>
    session.hasSession() ? 'checking' : 'signedOut',
  )

  // Bumped by retry(), to check a stored session again after an outage.
  const [attempt, setAttempt] = useState(0)

  // Resume a stored session at start (and on retry). A refused token signs out; an outage keeps
  // the stored session and says the server could not be reached (U14), so a backend restart does
  // not make the trader type their password again.
  useEffect(() => {
    if (!session.hasSession()) {
      return
    }
    const generation = session.generation
    let cancelled = false
    void (async () => {
      const outcome = await resume(session)
      if (!cancelled && generation === session.generation) {
        setUser(outcome.user)
        setStatus(outcome.status)
      }
    })()
    return () => {
      cancelled = true
    }
  }, [session, attempt])

  /** Checks the stored session again, after the server could not be reached. */
  const retry = useCallback(() => {
    setStatus(session.hasSession() ? 'checking' : 'signedOut')
    setAttempt((n) => n + 1)
  }, [session])

  // Follow sign-outs that happen anywhere (a refused refresh, another component).
  useEffect(
    () =>
      session.subscribe(() => {
        if (!session.hasSession()) {
          setUser(null)
          setStatus('signedOut')
        }
      }),
    [session],
  )

  /** Stores the tokens and loads who signed in. */
  const start = useCallback(
    async (tokens: TokenResponse) => {
      session.setTokens(tokens)
      const generation = session.generation
      const me = await fetchMe(tokens.accessToken).catch(() => null)
      if (generation !== session.generation) return
      if (!me) {
        session.clear()
        throw new Error('Could not verify identity')
      }
      setUser(me)
      setStatus('signedIn')
    },
    [session],
  )

  const signIn = useCallback(
    async (email: string, password: string) => {
      const generation = session.generation
      const answer = await login(email, password)
      if (generation !== session.generation) throw new Error('Session changed')
      if (isCodeChallenge(answer)) {
        return answer
      }
      await start(answer)
      return null
    },
    [session, start],
  )

  const completeSignIn = useCallback(
    async (challenge: string, code: string) => {
      const generation = session.generation
      const tokens = await loginWithCode(challenge, code)
      if (generation !== session.generation) throw new Error('Session changed')
      await start(tokens)
    },
    [session, start],
  )

  const signOut = useCallback(async () => {
    const token = session.refreshToken()
    session.clear()
    if (token) {
      await logout(token)
    }
  }, [session])

  const value = useMemo(
    () => ({ status, user, signIn, completeSignIn, signOut, retry }),
    [status, user, signIn, completeSignIn, signOut, retry],
  )
  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>
}

/**
 * Tries to resume a stored session: refresh the access token if needed, then read who it belongs
 * to. Tells a refusal (signed out) apart from an outage (still signed in, server not reachable).
 *
 * @param session the browser session
 */
async function resume(session: Session): Promise<{ status: AuthStatus; user: CurrentUser | null }> {
  const token = await session.accessToken()
  if (!token) {
    // A refused refresh clears the stored token; a failed one keeps it for a later try.
    return { status: session.hasSession() ? 'unavailable' : 'signedOut', user: null }
  }
  try {
    const me = await fetchMe(token)
    return me ? { status: 'signedIn', user: me } : { status: 'signedOut', user: null }
  } catch {
    return { status: 'unavailable', user: null }
  }
}
