import { refresh as refreshTokens, type TokenResponse } from '../api/authApi'

/** localStorage key of the refresh token, the only token that outlives a page reload. */
export const REFRESH_TOKEN_KEY = 'tradepilot.refreshToken'

/** localStorage key of a random id per sign-in; rotation keeps it, a new sign-in changes it. */
export const SESSION_ID_KEY = 'tradepilot.sessionId'

/** Web Locks name that keeps refreshes in different tabs one after another. */
const REFRESH_LOCK = 'tradepilot.refresh'

/** Refresh the access token this long before it expires, so a request never races the expiry. */
const EXPIRY_MARGIN_MS = 30_000

/** Minimal storage the session needs; the browser's localStorage, or a fake in tests. */
export interface TokenStorage {
  getItem(key: string): string | null
  setItem(key: string, value: string): void
  removeItem(key: string): void
}

/** Exchanges a refresh token for new tokens; the auth API by default, a fake in tests. */
export type Refresher = (refreshToken: string) => Promise<TokenResponse | null>

/**
 * The browser side of a signed-in session (ADR-0018).
 *
 * - The **access token** (15 minutes) lives only in memory, so a script that reads storage cannot
 *   find it and it disappears when the tab closes.
 * - The **refresh token** (14 days, single use) is kept in localStorage so a reload, a new tab
 *   and the phone Panic page (an installed app) stay signed in. The backend rotates it on every use and revokes the whole session if an old one
 *   is replayed, which limits the damage if it leaks.
 * - Refreshing is **single-flight**: when several requests find the token expired at once, they all
 *   wait for one refresh call. Two parallel refreshes would spend the same single-use token twice,
 *   and the server would treat the second as theft and end the session.
 *
 * Components subscribe to sign-in and sign-out through {@link subscribe}.
 */
export class Session {
  private access: { token: string; expiresAt: number } | null = null
  private inFlight: Promise<boolean> | null = null
  /** Bumped on every sign-in, sign-out and account change; late answers of an older one are ignored. */
  generation = 0
  private sessionId: string | null
  private readonly listeners = new Set<() => void>()
  private readonly storage: TokenStorage
  private readonly refresher: Refresher
  private readonly now: () => number

  /**
   * @param storage where the refresh token is kept
   * @param refresher calls the refresh endpoint
   * @param now clock, injectable for tests
   */
  constructor(storage: TokenStorage, refresher: Refresher, now: () => number = Date.now) {
    this.storage = storage
    this.refresher = refresher
    this.now = now
    this.sessionId = storage.getItem(SESSION_ID_KEY)
  }

  /** True when a refresh token exists, so the user can be (or already is) signed in. */
  hasSession(): boolean {
    return this.storage.getItem(REFRESH_TOKEN_KEY) != null
  }

  /**
   * Stores a fresh token pair after sign-in or refresh and notifies subscribers.
   *
   * @param tokens tokens returned by the backend
   */
  setTokens(tokens: TokenResponse): void {
    this.generation++
    this.inFlight = null
    this.sessionId = newSessionId()
    this.storage.setItem(SESSION_ID_KEY, this.sessionId)
    this.storeTokens(tokens)
  }

  private storeTokens(tokens: TokenResponse) {
    this.access = { token: tokens.accessToken, expiresAt: Date.parse(tokens.accessTokenExpiresAt) }
    this.storage.setItem(REFRESH_TOKEN_KEY, tokens.refreshToken)
    this.notify()
  }

  /** Forgets every token (sign-out, or a refresh the server refused) and notifies subscribers. */
  clear(): void {
    const hadSession = this.access != null || this.hasSession()
    this.generation++
    this.inFlight = null
    this.access = null
    this.sessionId = null
    this.storage.removeItem(REFRESH_TOKEN_KEY)
    this.storage.removeItem(SESSION_ID_KEY)
    if (hadSession) {
      this.notify()
    }
  }

  /** Current refresh token, needed to sign out on the server. */
  refreshToken(): string | null {
    return this.storage.getItem(REFRESH_TOKEN_KEY)
  }

  /**
   * Returns a valid access token, refreshing first when it is missing or about to expire.
   *
   * @returns the token, or null when signed out
   */
  async accessToken(): Promise<string | null> {
    if (this.access && this.access.expiresAt - EXPIRY_MARGIN_MS > this.now()) {
      return this.access.token
    }
    return (await this.refresh()) ? (this.access?.token ?? null) : null
  }

  /**
   * Buys a new token pair with the refresh token. Concurrent callers share one call.
   *
   * @returns true when the session is still valid
   */
  refresh(): Promise<boolean> {
    const generation = this.generation
    this.inFlight ??= this.doRefresh().finally(() => {
      if (generation === this.generation) this.inFlight = null
    })
    return this.inFlight
  }

  /**
   * Registers a listener for sign-in and sign-out.
   *
   * @returns a function that removes the listener
   */
  subscribe(listener: () => void): () => void {
    this.listeners.add(listener)
    return () => this.listeners.delete(listener)
  }

  /**
   * Follows another tab of the same browser (ADR-0070). Signing out there signs out here; signing in
   * there, possibly as someone else, reloads this tab so nothing of the old account stays on screen.
   *
   * @param key the storage key that changed, null when storage was cleared
   * @param newValue its new value
   * @param reload reloads the page
   */
  onOtherTab(key: string | null, newValue: string | null, reload: () => void): void {
    if (key === null || (key === REFRESH_TOKEN_KEY && newValue === null)) {
      if (this.access != null || this.sessionId != null) {
        this.generation++
        this.inFlight = null
        this.access = null
        this.sessionId = null
        this.notify()
      }
    } else if (key === SESSION_ID_KEY && newValue !== null && newValue !== this.sessionId) {
      reload()
    }
  }

  /**
   * Performs one refresh call; a refusal ends the session. Tabs take turns through the Web Locks
   * API where the browser has it, so two tabs never spend the same single-use refresh token.
   */
  private doRefresh(): Promise<boolean> {
    const locks = globalThis.navigator?.locks
    return locks ? locks.request(REFRESH_LOCK, () => this.refreshOnce()) : this.refreshOnce()
  }

  /** One refresh with the token stored now (another tab may have rotated it meanwhile). */
  private async refreshOnce(): Promise<boolean> {
    const generation = this.generation
    const token = this.refreshToken()
    if (!token) {
      return false
    }
    try {
      const tokens = await this.refresher(token)
      if (this.generation !== generation) return false
      if (tokens) {
        this.storeTokens(tokens)
        return true
      }
    } catch {
      // Network failure: keep the refresh token so a later attempt can still succeed.
      return false
    }
    this.clear()
    return false
  }

  /** Tells every subscriber that the session changed. */
  private notify(): void {
    this.listeners.forEach((listener) => listener())
  }
}

/** A random id for one sign-in. */
function newSessionId(): string {
  return globalThis.crypto?.randomUUID?.() ?? `${Date.now()}-${Math.random()}`
}

/** The app's one session, backed by localStorage and the real refresh endpoint. */
export const session = new Session(window.localStorage, refreshTokens)
window.addEventListener('storage', (event) => {
  if (event.storageArea === window.localStorage) {
    session.onOtherTab(event.key, event.newValue, () => window.location.reload())
  }
})
