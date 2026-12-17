import type { TradingModeInfo } from '../api/autopilotTypes'

/** How the top bar names where trades go (U01): never a bare "Live". */
export interface ModeLook {
  /** Short words for the badge. */
  label: string
  /** Longer words for the tooltip and screen readers. */
  detail: string
  /** Tailwind classes; the words carry the meaning, colour only repeats it. */
  tone: string
}

/**
 * Names the account's trading mode and the exchange environment.
 *
 * @param info the mode, or undefined while unknown
 * @param failed true when the mode could not be loaded
 */
export function describeMode(info: TradingModeInfo | undefined, failed: boolean): ModeLook {
  if (!info) {
    return {
      label: failed ? 'Mode unknown' : 'Checking mode…',
      detail: failed
        ? 'Could not load where trades go. Check the Autopilot page before trusting any order.'
        : 'Loading where trades go.',
      tone: 'border-slate-600 bg-slate-800 text-slate-300',
    }
  }
  if (info.mode === 'PAPER') {
    return {
      label: 'Practice only',
      detail:
        'Paper trading: allowed trades are recorded as practice. No order goes to any exchange.',
      tone: 'border-slate-500/50 bg-slate-500/15 text-slate-200',
    }
  }
  if (info.testnet) {
    return {
      label: 'Testnet orders',
      detail: `Real orders on the ${info.exchange || 'exchange'} testnet (demo money, never real money).`,
      tone: 'border-sky-500/40 bg-sky-500/15 text-sky-200',
    }
  }
  return {
    label: 'REAL MONEY',
    detail: `Real orders with real money on ${info.exchange || 'the exchange'}.`,
    tone: 'border-rose-500/60 bg-rose-500/20 text-rose-100',
  }
}
