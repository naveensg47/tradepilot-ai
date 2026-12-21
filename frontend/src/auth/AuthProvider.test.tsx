import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter, Route, Routes } from 'react-router'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { refresh, type TokenResponse } from '../api/authApi'
import { AuthProvider } from './AuthProvider'
import { RequireAuth } from './RequireAuth'
import { REFRESH_TOKEN_KEY, Session, type Refresher, type TokenStorage } from './session'

const TOKENS: TokenResponse = {
  tokenType: 'Bearer',
  accessToken: 'access',
  accessTokenExpiresAt: '2099-01-01T00:00:00Z',
  refreshToken: 'refresh-2',
  refreshTokenExpiresAt: '2099-01-14T00:00:00Z',
}

/** In-memory storage that already holds a refresh token, as after a page reload. */
function storedSession(): TokenStorage {
  const data = new Map<string, string>([[REFRESH_TOKEN_KEY, 'refresh-1']])
  return {
    getItem: (k) => data.get(k) ?? null,
    setItem: (k, v) => void data.set(k, v),
    removeItem: (k) => void data.delete(k),
  }
}

/** Answers GET /api/v1/auth/me with the given status. */
function meAnswers(status: number) {
  vi.stubGlobal(
    'fetch',
    vi.fn(async () =>
      status === 200
        ? new Response(JSON.stringify({ id: 'u1', email: 'a@x.io' }), { status: 200 })
        : new Response('{}', { status }),
    ),
  )
}

/** Renders a protected page and the sign-in page around the given session. */
function renderApp(session: Session) {
  render(
    <MemoryRouter initialEntries={['/home']}>
      <AuthProvider session={session}>
        <Routes>
          <Route
            path="/home"
            element={
              <RequireAuth>
                <p>Private page</p>
              </RequireAuth>
            }
          />
          <Route path="/login" element={<p>Sign-in page</p>} />
        </Routes>
      </AuthProvider>
    </MemoryRouter>,
  )
}

describe('AuthProvider resuming a stored session (U14)', () => {
  afterEach(() => vi.unstubAllGlobals())

  it('an outage keeps the session, says so, and Try again signs in once the server is back', async () => {
    meAnswers(200)
    const refresher = vi
      .fn<Refresher>()
      .mockRejectedValueOnce(new Error('offline'))
      .mockResolvedValue(TOKENS)
    const session = new Session(storedSession(), refresher)
    renderApp(session)

    expect(await screen.findByText("Can't reach the TradePilot server right now.")).toBeTruthy()
    expect(screen.queryByText('Sign-in page')).toBeNull()
    expect(session.hasSession()).toBe(true)

    await userEvent.click(screen.getByRole('button', { name: 'Try again' }))
    expect(await screen.findByText('Private page')).toBeTruthy()
  })

  it('a refused token signs out and goes to sign in', async () => {
    meAnswers(200)
    const session = new Session(storedSession(), vi.fn<Refresher>().mockResolvedValue(null))
    renderApp(session)

    expect(await screen.findByText('Sign-in page')).toBeTruthy()
    expect(session.hasSession()).toBe(false)
  })

  it('a server error while reading the user is an outage, not a sign-out', async () => {
    meAnswers(503)
    const session = new Session(storedSession(), vi.fn<Refresher>().mockResolvedValue(TOKENS))
    renderApp(session)

    expect(await screen.findByText("Can't reach the TradePilot server right now.")).toBeTruthy()
    expect(session.hasSession()).toBe(true)
  })

  it('a late answer for the old session cannot sign in after a sign-out', async () => {
    meAnswers(200)
    let answer: (tokens: TokenResponse) => void = () => {}
    const session = new Session(
      storedSession(),
      () => new Promise<TokenResponse>((resolve) => (answer = resolve)),
    )
    renderApp(session)
    expect(await screen.findByText('Checking your session…')).toBeTruthy()

    session.clear()
    answer(TOKENS)

    expect(await screen.findByText('Sign-in page')).toBeTruthy()
    expect(screen.queryByText('Private page')).toBeNull()
  })
})

describe('refresh (U14)', () => {
  afterEach(() => vi.unstubAllGlobals())

  it('returns null only when the server refuses the token, and throws on an outage', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn(async () => new Response('{}', { status: 401 })),
    )
    await expect(refresh('t')).resolves.toBeNull()
    vi.stubGlobal(
      'fetch',
      vi.fn(async () => new Response('{}', { status: 502 })),
    )
    await expect(refresh('t')).rejects.toThrow('HTTP 502')
  })
})
