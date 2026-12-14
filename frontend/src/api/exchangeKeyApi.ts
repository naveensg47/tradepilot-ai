import { getAuthJson, requestJson } from './http'

const EXCHANGE_KEY_API = '/api/v1/settings/exchange-key'

/** Where the Delta key the app signs with comes from (ADR-0057). */
export type KeySource = 'SETTINGS' | 'ENV' | 'NONE'

/** Settings › Exchange state. The key and secret themselves are never sent back. */
export interface ExchangeKeyStatus {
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

/** Reads what is saved and where the key in use comes from. */
export function fetchExchangeKey(): Promise<ExchangeKeyStatus> {
  return getAuthJson<ExchangeKeyStatus>(EXCHANGE_KEY_API)
}

/**
 * Saves the key and secret, encrypted, and checks them with Delta. Fails with the server's
 * explanation when Delta refuses them; the previous key then stays.
 *
 * @param apiKey API key from Delta
 * @param apiSecret API secret from Delta
 */
export function saveExchangeKey(apiKey: string, apiSecret: string): Promise<SaveKeyResult> {
  return requestJson<SaveKeyResult>(EXCHANGE_KEY_API, {
    method: 'PUT',
    auth: true,
    body: { apiKey: apiKey.trim(), apiSecret: apiSecret.trim() },
  })
}

/** Removes the saved key; the app goes back to the key in .env, if any. */
export function removeExchangeKey(): Promise<ExchangeKeyStatus> {
  return requestJson<ExchangeKeyStatus>(EXCHANGE_KEY_API, { method: 'DELETE', auth: true })
}
