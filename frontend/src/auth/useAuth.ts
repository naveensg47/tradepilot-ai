import { useContext } from 'react'
import { AuthContext, type AuthState } from './authContext'

/**
 * Returns the signed-in user and the sign-in and sign-out actions.
 *
 * @throws Error when used outside AuthProvider, which is a programming mistake
 */
export function useAuth(): AuthState {
  const state = useContext(AuthContext)
  if (!state) {
    throw new Error('useAuth must be used inside <AuthProvider>')
  }
  return state
}
