import { session } from '../auth/session'

/**
 * Error thrown for any non-2xx response. Carries the HTTP status so callers can tell "not found"
 * from "server down" and "signed out".
 */
export class ApiError extends Error {
  readonly status: number

  /**
   * @param status HTTP status code (0 when the server could not be reached)
   * @param message human-readable description
   */
  constructor(status: number, message: string) {
    super(message)
    this.name = 'ApiError'
    this.status = status
  }
}

/** Options of {@link requestJson}. */
export interface RequestOptions {
  method?: 'GET' | 'POST'
  body?: unknown
  /** Send the signed-in user's access token and refresh it when needed. */
  auth?: boolean
}

/**
 * Sends one request and returns the response, attaching the access token when asked.
 *
 * @param path absolute API path
 * @param options method, JSON body and whether to authenticate
 */
async function send(path: string, options: RequestOptions): Promise<Response> {
  const headers: Record<string, string> = { Accept: 'application/json' }
  if (options.body !== undefined) {
    headers['Content-Type'] = 'application/json'
  }
  if (options.auth) {
    const token = await session.accessToken()
    if (token) {
      headers.Authorization = `Bearer ${token}`
    }
  }
  return fetch(path, {
    method: options.method ?? 'GET',
    headers,
    body: options.body === undefined ? undefined : JSON.stringify(options.body),
  })
}

/**
 * Calls a JSON endpoint and fails on non-2xx responses.
 *
 * For authenticated calls a 401 means the access token was rejected (expired early, or the server
 * restarted with a new key). The client then refreshes the session once and retries; if that fails
 * too, the session is cleared, which sends the user to the sign-in page.
 *
 * @param path absolute API path
 * @param options method, JSON body and whether to authenticate
 * @returns the parsed body, or undefined for 204 No Content
 */
export async function requestJson<T>(path: string, options: RequestOptions = {}): Promise<T> {
  let response = await send(path, options)
  if (response.status === 401 && options.auth) {
    const refreshed = await session.refresh()
    if (refreshed) {
      response = await send(path, options)
    }
    if (response.status === 401) {
      session.clear()
    }
  }
  if (!response.ok) {
    throw new ApiError(
      response.status,
      `${options.method ?? 'GET'} ${path} failed with ${response.status}`,
    )
  }
  return response.status === 204 ? (undefined as T) : ((await response.json()) as T)
}

/**
 * GETs a public JSON resource.
 *
 * @param path absolute API path
 */
export function getJson<T>(path: string): Promise<T> {
  return requestJson<T>(path)
}

/**
 * GETs a JSON resource that needs a signed-in user.
 *
 * @param path absolute API path
 */
export function getAuthJson<T>(path: string): Promise<T> {
  return requestJson<T>(path, { auth: true })
}
