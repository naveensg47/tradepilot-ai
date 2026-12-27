import type { ExchangeAccount } from '../api/autopilotTypes'

/**
 * The open trades' live result (U02): the sum of the trades with a live price, and how many were
 * left out because their price is not known yet. Null when none could be priced, never zero.
 *
 * @param usd each open trade's live result in USD, null when unknown
 */
export function openResult(usd: (number | null | undefined)[]): {
  usd: number | null
  unpriced: number
} {
  const known = usd.filter((v): v is number => v != null && Number.isFinite(v))
  return {
    usd: known.length === 0 ? null : known.reduce((a, b) => a + b, 0),
    unpriced: usd.length - known.length,
  }
}

/**
 * The balance tile (U02): the exchange balance, or a dash with the reason, never a made-up zero.
 *
 * @param account the exchange read, if loaded
 * @param failed true when it could not be loaded at all
 */
export function balanceView(
  account: ExchangeAccount | undefined,
  failed: boolean,
): { value: number | null; hint: string | undefined } {
  if (failed) return { value: null, hint: 'Could not reach the backend' }
  if (!account) return { value: null, hint: undefined }
  const n = account.balance == null ? NaN : Number(account.balance)
  if (!Number.isFinite(n)) {
    return { value: null, hint: account.error ? `Unknown: ${account.error}` : 'Unknown' }
  }
  return { value: n, hint: account.testnet ? 'Delta testnet (test money)' : 'Delta' }
}
