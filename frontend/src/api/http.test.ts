import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { session } from '../auth/session'
import { ApiError, getAuthJson, getJson } from './http'

/** Builds a fetch Response with a JSON body. */
const json = (status: number, body: unknown = {}) =>
  new Response(JSON.stringify(body), { status, headers: { 'Content-Type': 'application/json' } })

describe('http client', () => {
  const fetchMock = vi.fn<typeof fetch>()

  beforeEach(() => {
    vi.stubGlobal('fetch', fetchMock)
    vi.spyOn(session, 'accessToken').mockResolvedValue('token-1')
  })

  afterEach(() => {
    vi.restoreAllMocks()
    vi.unstubAllGlobals()
    fetchMock.mockReset()
  })

  it('never retries an old account request after a session change', async () => {
    const refresh = vi.spyOn(session, 'refresh')
    fetchMock.mockImplementationOnce(async () => {
      session.clear()
      return json(401)
    })
    await expect(getAuthJson('/private')).rejects.toThrow('Session changed')
    expect(refresh).not.toHaveBeenCalled()
    expect(fetchMock).toHaveBeenCalledTimes(1)
  })

  it('drops a response whose body was read after a sign-out', async () => {
    fetchMock.mockResolvedValue({
      ok: true,
      status: 200,
      json: async () => {
        session.clear()
        return 'account A data'
      },
    } as unknown as Response)
    await expect(getAuthJson('/private')).rejects.toThrow('Session changed')
  })

  it('sends public requests without a token', async () => {
    fetchMock.mockResolvedValue(json(200, [1]))
    await expect(getJson('/api/v1/market/tickers')).resolves.toEqual([1])
    const headers = fetchMock.mock.calls[0][1]?.headers as Record<string, string>
    expect(headers.Authorization).toBeUndefined()
  })

  it('adds the bearer token, and refreshes once and retries after a 401', async () => {
    const refresh = vi.spyOn(session, 'refresh').mockResolvedValue(true)
    fetchMock.mockResolvedValueOnce(json(401)).mockResolvedValueOnce(json(200, { ok: true }))
    await expect(getAuthJson('/api/v1/insights/decisions')).resolves.toEqual({ ok: true })
    const headers = fetchMock.mock.calls[0][1]?.headers as Record<string, string>
    expect(headers.Authorization).toBe('Bearer token-1')
    expect(refresh).toHaveBeenCalledTimes(1)
    expect(fetchMock).toHaveBeenCalledTimes(2)
  })

  it('signs out when the retry is still refused', async () => {
    vi.spyOn(session, 'refresh').mockResolvedValue(false)
    const clear = vi.spyOn(session, 'clear')
    fetchMock.mockResolvedValue(json(401))
    await expect(getAuthJson('/x')).rejects.toBeInstanceOf(ApiError)
    expect(clear).toHaveBeenCalled()
  })

  it('reports the status of other failures', async () => {
    fetchMock.mockResolvedValue(json(404))
    await expect(getJson('/missing')).rejects.toMatchObject({ status: 404 })
  })
})
