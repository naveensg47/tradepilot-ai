import { act, render } from '@testing-library/react'
import { useQueryClient, type QueryClient } from '@tanstack/react-query'
import { expect, it, vi } from 'vitest'
import { session } from './auth/session'
import { SessionApp } from './SessionApp'

let current: QueryClient
vi.mock('./App', () => ({
  default: function CacheProbe() {
    current = useQueryClient()
    return null
  },
}))

it('isolates account B from cached and late account A data', async () => {
  const signIn = (id: string) =>
    session.setTokens({
      accessToken: id,
      refreshToken: id,
      tokenType: 'Bearer',
      accessTokenExpiresAt: '2030-01-01T00:00:00Z',
      refreshTokenExpiresAt: '2030-01-02T00:00:00Z',
    })
  signIn('A')
  const app = render(<SessionApp />)
  try {
    const a = current
    a.setQueryData(['private'], 'A')
    act(() => signIn('B'))
    expect(current).not.toBe(a)
    expect(current.getQueryData(['private'])).toBeUndefined()
    expect(a.getQueryData(['private'])).toBeUndefined()
    a.setQueryData(['private'], 'late A')
    expect(current.getQueryData(['private'])).toBeUndefined()
  } finally {
    app.unmount()
    session.clear()
  }
})
