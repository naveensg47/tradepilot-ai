import { describe, expect, it, vi } from 'vitest'
import type { TokenResponse } from '../api/authApi'
import { REFRESH_TOKEN_KEY, SESSION_ID_KEY, Session, type TokenStorage } from './session'

/** In-memory stand-in for localStorage. */
function memoryStorage(initial: Record<string, string> = {}): TokenStorage {
  const data = new Map(Object.entries(initial))
  return {
    getItem: (k) => data.get(k) ?? null,
    setItem: (k, v) => void data.set(k, v),
    removeItem: (k) => void data.delete(k),
  }
}

const NOW = Date.parse('2026-12-07T12:00:00Z')

/** Token pair whose access token expires `minutes` after NOW. */
function tokens(access: string, refresh: string, minutes = 15): TokenResponse {
  return {
    tokenType: 'Bearer',
    accessToken: access,
    accessTokenExpiresAt: new Date(NOW + minutes * 60_000).toISOString(),
    refreshToken: refresh,
    refreshTokenExpiresAt: new Date(NOW + 14 * 86_400_000).toISOString(),
  }
}

describe('Session', () => {
  it('serves a fresh access token from memory without refreshing', async () => {
    const refresher = vi.fn()
    const session = new Session(memoryStorage(), refresher, () => NOW)
    session.setTokens(tokens('a1', 'r1'))
    expect(await session.accessToken()).toBe('a1')
    expect(refresher).not.toHaveBeenCalled()
  })

  it('refreshes an access token about to expire, once for parallel callers', async () => {
    const refresher = vi.fn(async () => tokens('a2', 'r2'))
    const storage = memoryStorage()
    const session = new Session(storage, refresher, () => NOW)
    session.setTokens(tokens('a1', 'r1', 0.25)) // 15 s left: inside the safety margin
    const results = await Promise.all([session.accessToken(), session.accessToken()])
    expect(results).toEqual(['a2', 'a2'])
    expect(refresher).toHaveBeenCalledTimes(1)
    expect(refresher).toHaveBeenCalledWith('r1')
    expect(storage.getItem(REFRESH_TOKEN_KEY)).toBe('r2')
  })

  it('resumes after a reload from the stored refresh token', async () => {
    const refresher = vi.fn(async () => tokens('a9', 'r9'))
    const session = new Session(memoryStorage({ [REFRESH_TOKEN_KEY]: 'r8' }), refresher, () => NOW)
    expect(session.hasSession()).toBe(true)
    expect(await session.accessToken()).toBe('a9')
  })

  it('signs out when the server refuses the refresh token', async () => {
    const listener = vi.fn()
    const session = new Session(memoryStorage({ [REFRESH_TOKEN_KEY]: 'old' }), async () => null)
    session.subscribe(listener)
    expect(await session.accessToken()).toBeNull()
    expect(session.hasSession()).toBe(false)
    expect(listener).toHaveBeenCalled()
  })

  it('keeps the session when the network fails during a refresh', async () => {
    const session = new Session(memoryStorage({ [REFRESH_TOKEN_KEY]: 'r1' }), async () => {
      throw new TypeError('Failed to fetch')
    })
    expect(await session.refresh()).toBe(false)
    expect(session.hasSession()).toBe(true)
  })
})

it('ignores refresh completion after account replacement', async () => {
  const session = new Session(
    memoryStorage(),
    async () => tokens('old', 'rotated'),
    () => NOW,
  )
  session.setTokens(tokens('old', 'first'))
  const pending = session.refresh()
  session.setTokens(tokens('new', 'second'))
  expect(await pending).toBe(false)
  expect(await session.accessToken()).toBe('new')
})

describe('Session across tabs', () => {
  it('signs out here when another tab signs out', async () => {
    const storage = memoryStorage()
    const session = new Session(
      storage,
      async () => null,
      () => NOW,
    )
    session.setTokens(tokens('a1', 'r1'))
    const before = session.generation
    storage.removeItem(REFRESH_TOKEN_KEY)
    session.onOtherTab(REFRESH_TOKEN_KEY, null, () => {})
    expect(session.generation).toBeGreaterThan(before)
    expect(await session.accessToken()).toBeNull()
  })

  it('reloads when another tab signs in, but not when it only rotates the token', () => {
    const storage = memoryStorage()
    const session = new Session(
      storage,
      async () => null,
      () => NOW,
    )
    session.setTokens(tokens('a1', 'r1'))
    const reload = vi.fn()
    session.onOtherTab(REFRESH_TOKEN_KEY, 'r2', reload)
    session.onOtherTab(SESSION_ID_KEY, storage.getItem(SESSION_ID_KEY), reload)
    expect(reload).not.toHaveBeenCalled()
    session.onOtherTab(SESSION_ID_KEY, 'someone-else', reload)
    expect(reload).toHaveBeenCalledOnce()
  })

  it('keeps the same sign-in id when the token is refreshed', async () => {
    const storage = memoryStorage()
    const session = new Session(
      storage,
      async () => tokens('a2', 'r2'),
      () => NOW,
    )
    session.setTokens(tokens('a1', 'r1', 0))
    const id = storage.getItem(SESSION_ID_KEY)
    expect(await session.accessToken()).toBe('a2')
    expect(storage.getItem(SESSION_ID_KEY)).toBe(id)
  })
})

it('does not resurrect a session when logout wins a refresh race', async () => {
  const s = new Session(
    memoryStorage(),
    async () => tokens('late', 'late'),
    () => NOW,
  )
  s.setTokens(tokens('a', 'r'))
  const pending = s.refresh()
  s.clear()
  expect(await pending).toBe(false)
  expect(s.refreshToken()).toBeNull()
  expect(await s.accessToken()).toBeNull()
})
