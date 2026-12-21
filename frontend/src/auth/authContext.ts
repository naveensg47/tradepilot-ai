import { createContext } from 'react'
import type { CodeChallenge, CurrentUser } from '../api/authApi'

/**
 * Where the app is in signing the user in. `unavailable`: a stored session exists but the server
 * could not be reached to check it (an outage, not a refusal; U14).
 */
export type AuthStatus = 'checking' | 'signedIn' | 'signedOut' | 'unavailable'

/** What {@link useAuth} gives components. */
export interface AuthState {
  status: AuthStatus
  user: CurrentUser | null
  /**
   * Signs in; throws LoginError so the page can say why it failed. Returns a challenge instead
   * when the account also needs an authenticator code (two-step sign-in).
   */
  signIn: (email: string, password: string) => Promise<CodeChallenge | null>
  /** Finishes a two-step sign-in with the code; throws LoginError. */
  completeSignIn: (challenge: string, code: string) => Promise<void>
  /** Signs out on the server and in the browser. */
  signOut: () => Promise<void>
  /** Checks a stored session again after the server could not be reached. */
  retry: () => void
}

/** React context holding the auth state; read it with useAuth(). */
export const AuthContext = createContext<AuthState | null>(null)
