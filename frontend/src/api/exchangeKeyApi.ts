import { getAuthJson, requestJson } from './http'
import type { Venue } from './venueApi'

const EXCHANGE_KEY_API = '/api/v1/settings/exchange-key'

/** Where the Delta key the app signs with comes from (ADR-0057). */
export type KeySource = 'SETTINGS' | 'ENV' | 'NONE'

/** Settings › Exchange state. The key and secret themselves are never sent back. */
export interface ExchangeKeyStatus {
  /** The Delta account this key is for (ADR-0109); absent from older servers (testnet). */
  venue?: Venue
  /** False when the server has no TRADEPILOT_ENCRYPTION_KEY, so nothing can be saved. */
  available: boolean
  /** Whether this account has a key saved here. */
  saved: boolean
  /** Last four characters of the saved key, or null. */
  keyHint: string | null
  /** When it was saved (ISO time), or null. */
  savedAt: string | null
  /** Where the key in use comes from. */
  source: KeySource
}

/** Result of saving: ACCEPTED when Delta took it, NOT_CHECKED when it could not be asked. */
export interface SaveKeyResult {
  status: ExchangeKeyStatus
  check: 'ACCEPTED' | 'NOT_CHECKED'
  /** Plain-language result to show. */
  message: string
}

/** The endpoint for one Delta account's key. */
function keyUrl(venue: Venue): string {
  return `${EXCHANGE_KEY_API}?venue=${venue}`
}

/**
 * Reads what is saved for one Delta account and where its key comes from.
 *
 * @param venue the testnet or the real account
 */
export function fetchExchangeKey(venue: Venue = 'TESTNET'): Promise<ExchangeKeyStatus> {
  return getAuthJson<ExchangeKeyStatus>(keyUrl(venue))
}

/**
 * Saves the key and secret, encrypted, and checks them with Delta. Fails with the server's
 * explanation when Delta refuses them; the previous key then stays.
 *
 * @param apiKey API key from Delta
 * @param apiSecret API secret from Delta
 * @param venue the testnet or the real account
 */
export function saveExchangeKey(
  apiKey: string,
  apiSecret: string,
  venue: Venue = 'TESTNET',
): Promise<SaveKeyResult> {
  return requestJson<SaveKeyResult>(keyUrl(venue), {
    method: 'PUT',
    auth: true,
    body: { apiKey: apiKey.trim(), apiSecret: apiSecret.trim() },
  })
}

/**
 * Removes one Delta account's saved key; the app goes back to the key in .env, if any.
 *
 * @param venue the testnet or the real account
 */
export function removeExchangeKey(venue: Venue = 'TESTNET'): Promise<ExchangeKeyStatus> {
  return requestJson<ExchangeKeyStatus>(keyUrl(venue), { method: 'DELETE', auth: true })
}
