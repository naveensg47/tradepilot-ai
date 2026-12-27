import { getAuthJson, requestJson } from './http'

const VENUE_API = '/api/v1/autopilot/venue'

/** Query key of the Delta account choice; the mode badge and trades refresh after a switch. */
export const VENUE_KEY = ['autopilot', 'venue'] as const

/** Which Delta account the app trades on (ADR-0109). */
export type Venue = 'TESTNET' | 'LIVE'

/** GET/PUT /api/v1/autopilot/venue. */
export interface VenueInfo {
  /** The account in use. */
  venue: Venue
  /** True when the account in use is a test exchange (demo money). */
  testnet: boolean
  /** Whether a testnet key is set up (Settings › Exchange or .env). */
  testnetKey: boolean
  /** Whether a real-account key is set up. */
  liveKey: boolean
  /** False when the server forbids real money (TRADEPILOT_TRADING_LIVE_ENABLED=false). */
  liveAllowed: boolean
  /** Autopilot trades still open; a switch waits for them. */
  openTrades: number
  /** Why the other account cannot be chosen now; null when it can. */
  blocker: string | null
  /** Balance of the new account right after a switch (USD), else null. */
  balance: string | null
}

/**
 * The end of an address that asks for one Delta account's results (ADR-0153).
 *
 * @param venue the account; left out, the backend uses the account in use
 * @param join `?` or `&`, whichever the address needs
 */
export function venueParam(venue: Venue | undefined, join: '?' | '&' = '&'): string {
  return venue ? `${join}venue=${venue}` : ''
}

/** Reads which Delta account is in use and whether the other can be chosen. */
export function fetchVenue(): Promise<VenueInfo> {
  return getAuthJson<VenueInfo>(VENUE_API)
}

/**
 * Switches the Delta account at once. The real account needs the password; a wrong one fails
 * with 400, a switch that is not possible now (open trades, no key) with 409 and a plain reason.
 *
 * @param venue the account to use
 * @param password the account password, for the real account only
 */
export function switchVenue(venue: Venue, password?: string): Promise<VenueInfo> {
  return requestJson<VenueInfo>(VENUE_API, {
    method: 'PUT',
    body: { venue, password: password ?? null },
    auth: true,
  })
}
