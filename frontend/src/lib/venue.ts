import type { Venue } from '../api/venueApi'

/**
 * Plain words for the Delta account choice (ADR-0109). Kept here so the card, the settings page
 * and the trades list say the same thing.
 */

/** Short names of the two accounts. */
export const VENUE_LABELS: Readonly<Record<Venue, string>> = {
  TESTNET: 'Delta testnet',
  LIVE: 'My real Delta account',
}

/** One line under each choice. */
export const VENUE_HINTS: Readonly<Record<Venue, string>> = {
  TESTNET: 'Demo money. Safe for trying the autopilot.',
  LIVE: 'Real money. Orders go to your own Delta account.',
}

/**
 * Whether a trade went to the real account, for its badge.
 *
 * @param venue the trade's account; older servers send nothing, which means the testnet
 */
export function isRealMoney(venue: Venue | null | undefined): boolean {
  return venue === 'LIVE'
}
