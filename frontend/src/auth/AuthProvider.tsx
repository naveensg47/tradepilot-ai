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

  // Resume a stored session once at start.
  useEffect(() => {
    if (!session.hasSession()) {
      return
    }
    const generation = session.generation
    let cancelled = false
    void (async () => {
      const token = await session.accessToken()
      const me = token ? await fetchMe(token).catch(() => null) : null
      if (!cancelled && generation === session.generation) {
        setUser(me)
        setStatus(me ? 'signedIn' : 'signedOut')
      }
    })()
    return () => {
      cancelled = true
    }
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
    () => ({ status, user, signIn, completeSignIn, signOut }),
    [status, user, signIn, completeSignIn, signOut],
  )
  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>
}
