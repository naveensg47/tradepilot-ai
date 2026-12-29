import { session } from '../auth/session'

/**
 * Error thrown for any non-2xx response. Carries the HTTP status so callers can tell "not found"
 * from "server down" and "signed out".
 */
export class ApiError extends Error {
  readonly status: number
  /** The server's plain-language explanation (problem detail), when it sent one. */
  readonly detail: string | null

  /**
   * @param status HTTP status code (0 when the server could not be reached)
   * @param message human-readable description
   * @param detail the server's explanation, for example "Risk per trade must be between 0.1 and 1"
   */
  constructor(status: number, message: string, detail: string | null = null) {
    super(message)
    this.name = 'ApiError'
    this.status = status
    this.detail = detail
  }
}

/**
 * The text to show for a failed call: the server's own explanation when it gave one.
 *
 * @param error what was thrown
 * @param fallback plain words when there is no explanation
 */
export function errorText(error: unknown, fallback: string): string {
  return error instanceof ApiError && error.detail ? error.detail : fallback
}

/**
 * Reads the `detail` of an RFC 7807 problem response; null when the body is not one.
 *
 * @param response a failed response
 */
async function problemDetail(response: Response): Promise<string | null> {
  try {
    const body = (await response.json()) as { detail?: unknown }
    return typeof body.detail === 'string' ? body.detail : null
  } catch {
    return null
  }
}

/** Options of {@link requestJson}. */
export interface RequestOptions {
  method?: 'GET' | 'POST' | 'PUT' | 'DELETE'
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
  const generation = session.generation
  const checkIdentity = () => {
    if (options.auth && generation !== session.generation) throw new Error('Session changed')
  }
  let response = await send(path, options)
  checkIdentity()
  if (response.status === 401 && options.auth) {
    const refreshed = await session.refresh()
    checkIdentity()
    if (refreshed) {
      response = await send(path, options)
      checkIdentity()
    }
    if (response.status === 401) {
      session.clear()
    }
  }
  if (!response.ok) {
    throw new ApiError(
      response.status,
      `${options.method ?? 'GET'} ${path} failed with ${response.status}`,
      await problemDetail(response),
    )
  }
  if (response.status === 204) {
    return undefined as T
  }
  // Reading the body is another wait: the account may change meanwhile, so check again before
  // handing the old account's data to the caller.
  const body = (await response.json()) as T
  checkIdentity()
  return body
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
