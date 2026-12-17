import type { ExchangeAccount } from '../api/autopilotTypes'
import type { ScoreLine } from '../api/insightsTypes'
import { assetName } from './decisions'
import { signedPoints } from './scorecard'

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

/**
 * The AI's points per market (U02, U08): gold and Bitcoin points are never added together,
 * because a point of gold and a point of Bitcoin are different sizes.
 *
 * @param lines the scorecard lines, the ALL line included or not
 * @returns for example "Gold +12.5 pts · Bitcoin −300 pts"
 */
export function pointsByMarket(lines: ScoreLine[]): string {
  return lines
    .filter((l) => l.symbol !== 'ALL' && l.calls > 0)
    .map((l) => `${assetName(l.symbol)} ${signedPoints(l.netPoints)}`)
    .join(' · ')
}
