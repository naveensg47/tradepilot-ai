import type { Venue } from '../api/venueApi'
import { isRealMoney } from '../lib/venue'

/**
 * Marks a single trade that used real money (ADR-0109); nothing for a testnet trade.
 *
 * @param venue the trade's Delta account
 */
export function RealMoneyBadge({ venue }: { venue: Venue | null | undefined }) {
  if (!isRealMoney(venue)) return null
  return (
    <span className="rounded-full border border-rose-500/60 bg-rose-500/20 px-2 py-0.5 text-xs font-semibold whitespace-nowrap text-rose-100">
      Real money
    </span>
  )
}
