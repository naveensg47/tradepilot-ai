/**
 * Calls to the backend's /api/v1/auth endpoints (built in the security baseline, ADR-0009).
 * They use plain fetch rather than {@link requestJson} because they manage the tokens themselves.
 */

/** Tokens returned by login and refresh; mirrors the backend's TokenResponse. */
export interface TokenResponse {
  tokenType: string
  accessToken: string
  /** ISO-8601 expiry of the access token (15 minutes after issue). */
  accessTokenExpiresAt: string
  /** Single-use token that buys a new pair; rotates on every refresh. */
  refreshToken: string
  refreshTokenExpiresAt: string
}

/** The signed-in account; mirrors the backend's UserResponse. */
export interface CurrentUser {
  id: string
  email: string
  roles: string[]
}

/**
 * Login answer when two-step sign-in is on (ADR-0054): the password was right, now send the
 * challenge back with the code from the authenticator app.
 */
export interface CodeChallenge {
  codeRequired: true
  challenge: string
  /** ISO-8601 time the code step closes (5 minutes). */
  challengeExpiresAt: string
}

/** Why a sign-in failed, in terms the page can show. */
export type LoginFailure = 'invalid' | 'locked' | 'unavailable' | 'wrongCode' | 'expired'

/** Error thrown by {@link login}. */
export class LoginError extends Error {
  readonly reason: LoginFailure

  /** @param reason what went wrong */
  constructor(reason: LoginFailure) {
    super(`Sign-in failed: ${reason}`)
    this.name = 'LoginError'
    this.reason = reason
  }
}

const AUTH_API = '/api/v1/auth'

/**
 * POSTs JSON to an auth endpoint.
 *
 * @param path endpoint below /api/v1/auth
 * @param body request body
 */
function post(path: string, body: unknown, token?: string): Promise<Response> {
  return fetch(`${AUTH_API}${path}`, {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      Accept: 'application/json',
      ...(token ? { Authorization: `Bearer ${token}` } : {}),
    },
    body: JSON.stringify(body),
  })
}

/**
 * Signs in with email and password.
 *
 * @returns tokens, or a challenge when the account also needs an authenticator code
 * @throws LoginError invalid credentials (401), locked after repeated failures (423 or 429), or
 *     anything else
 */
export async function login(
  email: string,
  password: string,
): Promise<TokenResponse | CodeChallenge> {
  let response: Response
  try {
    response = await post('/login', { email, password })
  } catch {
    throw new LoginError('unavailable')
  }
  if (response.ok) {
    return (await response.json()) as TokenResponse | CodeChallenge
  }
  if (response.status === 401 || response.status === 400) {
    throw new LoginError('invalid')
  }
  if (response.status === 423 || response.status === 429) {
    throw new LoginError('locked')
  }
  throw new LoginError('unavailable')
}

/** Whether a login answer asks for an authenticator code instead of giving tokens. */
export function isCodeChallenge(answer: TokenResponse | CodeChallenge): answer is CodeChallenge {
  return 'codeRequired' in answer && answer.codeRequired === true
}

/**
 * Finishes a two-step sign-in with the six-digit app code or a recovery code.
 *
 * @param challenge the value {@link login} returned
 * @param code what the trader typed
 * @throws LoginError wrongCode (400), expired (401: timed out or too many wrong codes, type the
 *     password again), locked (429), or unavailable
 */
export async function loginWithCode(challenge: string, code: string): Promise<TokenResponse> {
  let response: Response
  try {
    response = await post('/login/code', { challenge, code: code.trim() })
  } catch {
    throw new LoginError('unavailable')
  }
  if (response.ok) {
    return (await response.json()) as TokenResponse
  }
  if (response.status === 400) {
    throw new LoginError('wrongCode')
  }
  if (response.status === 401) {
    throw new LoginError('expired')
  }
  if (response.status === 423 || response.status === 429) {
    throw new LoginError('locked')
  }
  throw new LoginError('unavailable')
}

/**
 * Exchanges a refresh token for a new pair. Returns null when the server refuses it (expired,
 * revoked or already used), so the caller signs the user out.
 *
 * @param refreshToken the current refresh token
 */
export async function refresh(refreshToken: string): Promise<TokenResponse | null> {
  const response = await post('/refresh', { refreshToken })
  if (response.ok) {
    return (await response.json()) as TokenResponse
  }
  if (isRefusal(response.status)) {
    return null
  }
  // A server error or a proxy that cannot reach the backend: an outage, not a refusal (U14).
  throw new Error(`Refresh failed with HTTP ${response.status}`)
}

/**
 * Whether an HTTP status means the server looked at the token and said no (sign in again), as
 * opposed to an outage or a server error, after which the same token may still work (U14).
 *
 * @param status the HTTP status
 */
export function isRefusal(status: number): boolean {
  return status === 400 || status === 401 || status === 403
}

/**
 * Revokes the session on the server. Errors are ignored: the browser forgets the tokens anyway.
 *
 * @param refreshToken the current refresh token
 */
export async function logout(refreshToken: string): Promise<void> {
  try {
    await post('/logout', { refreshToken })
  } catch {
    // Signing out locally is what matters; the token expires on the server by itself.
  }
}

/**
 * Reads who the access token belongs to.
 *
 * @param accessToken a valid access token
 * @returns the user, or null when the server refused the token
 * @throws Error when the server could not be reached or failed, so a caller can tell an outage
 *     from a refusal (U14)
 */
export async function fetchMe(accessToken: string): Promise<CurrentUser | null> {
  const response = await fetch(`${AUTH_API}/me`, {
    headers: { Accept: 'application/json', Authorization: `Bearer ${accessToken}` },
  })
  if (response.ok) {
    return (await response.json()) as CurrentUser
  }
  if (isRefusal(response.status)) {
    return null
  }
  throw new Error(`Reading the signed-in user failed with HTTP ${response.status}`)
}
