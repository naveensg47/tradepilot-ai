import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter, Route, Routes } from 'react-router'
import { describe, expect, it, vi } from 'vitest'
import { LoginError } from '../api/authApi'
import { AuthContext, type AuthState } from '../auth/authContext'
import { LoginPage } from './LoginPage'

/** Renders the login page with a fake auth state. */
function renderPage(auth: Partial<AuthState>) {
  const value: AuthState = {
    status: 'signedOut',
    user: null,
    signIn: vi.fn().mockResolvedValue(null),
    completeSignIn: vi.fn().mockResolvedValue(undefined),
    signOut: vi.fn(),
    retry: vi.fn(),
    ...auth,
  }
  render(
    <AuthContext.Provider value={value}>
      <MemoryRouter initialEntries={['/login']}>
        <Routes>
          <Route path="/login" element={<LoginPage />} />
          <Route path="/accounts" element={<p>Account choice</p>} />
        </Routes>
      </MemoryRouter>
    </AuthContext.Provider>,
  )
  return value
}

/** Fills in and submits the password step. */
async function typePassword() {
  await userEvent.type(screen.getByLabelText('Email'), 'a@x.io')
  await userEvent.type(screen.getByLabelText('Password'), 'correct horse battery')
  await userEvent.click(screen.getByRole('button', { name: 'Sign in' }))
}

describe('LoginPage', () => {
  it('asks for the authenticator code when two-step sign-in is on', async () => {
    const auth = renderPage({
      signIn: vi.fn().mockResolvedValue({
        codeRequired: true,
        challenge: 'ch-1',
        challengeExpiresAt: '2026-12-14T08:00:00Z',
      }),
    })
    await typePassword()

    expect(await screen.findByText('Enter your code')).toBeTruthy()
    await userEvent.type(screen.getByLabelText('Code'), '123456')
    await userEvent.click(screen.getByRole('button', { name: 'Sign in' }))

    expect(auth.completeSignIn).toHaveBeenCalledWith('ch-1', '123456')
    expect(await screen.findByText('Account choice')).toBeTruthy()
  })

  it('goes back to the password when the code step timed out', async () => {
    renderPage({
      signIn: vi.fn().mockResolvedValue({
        codeRequired: true,
        challenge: 'ch-1',
        challengeExpiresAt: '2026-12-14T08:00:00Z',
      }),
      completeSignIn: vi.fn().mockRejectedValue(new LoginError('expired')),
    })
    await typePassword()
    await userEvent.type(await screen.findByLabelText('Code'), '123456')
    await userEvent.click(screen.getByRole('button', { name: 'Sign in' }))

    expect(await screen.findByText(/timed out/)).toBeTruthy()
    expect(screen.getByLabelText('Password')).toBeTruthy()
  })
})
