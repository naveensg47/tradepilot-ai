import type { RobustnessReport, TradingStyle, Verdict } from '../api/researchTypes'
import { assetName } from './decisions'
import { beatsLuck } from './luck'

/**
 * What strategies that had passed every check did after they were picked (ADR-0147). Money is per
 * $100 risked on a trade, after costs.
 */
export interface AfterPicking {
  /** Picks followed; the same strategy picked again in a later month counts again. */
  picks: number
  /** How many different strategies those picks were. */
  different: number
  /** Average result the search showed when it picked them. */
  shown: number
  /** Average result in the three months after picking. */
  after: number
  /** Where the prices came from, and since when picks were made. */
  prices: string
}

/** The day the study was run; its numbers do not update themselves. */
export const AFTER_PICKING_MEASURED = '27 Dec 2026'

/**
 * Results of the study of 27 Dec 2026, intraday and swing together: the search was run again as of
 * the start of each past month and its picks followed afterwards. Rerun the study to change them.
 */
const RECORDS: Readonly<Record<string, AfterPicking>> = {
  BTCUSD: {
    picks: 29,
    different: 17,
    shown: 22,
    after: -16,
    prices: 'Delta prices, picks made since January 2025',
  },
  XAUTUSD: {
    picks: 79,
    different: 34,
    shown: 23,
    after: 1,
    prices:
      'gold futures prices on 1-hour and 4-hour candles, picks made since May 2025, because Delta has too little gold history',
  },
}

/** Dollars with the sign in front, for example "+$22". */
function signed(dollars: number): string {
  return `${dollars < 0 ? '-' : '+'}$${Math.abs(dollars)}`
}

/** The record in words: a sentence that is always shown, and how it was measured. */
export interface AfterPickingText {
  summary: string
  detail: string | null
}

/**
 * The after-picking record for one market and trade type, or null for a market nobody measured.
 *
 * @param symbol market
 * @param style trade type; scalps were not part of the study
 */
export function afterPickingText(symbol: string, style: TradingStyle): AfterPickingText | null {
  const record = RECORDS[symbol]
  if (!record) {
    return null
  }
  if (style === 'SCALP') {
    return {
      summary: 'Nobody has measured yet how scalps do after they are picked.',
      detail: null,
    }
  }
  return {
    summary: `Earlier ${assetName(symbol)} picks that passed the older checks showed ${signed(record.shown)} a trade in tests, then averaged ${signed(record.after)} in the next three months (per $100 risked, after costs).`,
    detail: `Measured on ${AFTER_PICKING_MEASURED} with ${record.prices}. It covers ${record.picks} intraday and swing picks, ${record.different} of them different strategies. It is an average, so one strategy can do better or worse.`,
  }
}

/**
 * The line for the review before adopting, or null when the strategy did not pass every check. The
 * record is about the checks before the comparison with luck (ADR-0150), so a strategy that beat
 * luck does not get it.
 */
export function afterPickingFact(item: {
  symbol: string
  style: TradingStyle
  verdict: Verdict
  robustness?: RobustnessReport | null
}): string | null {
  return item.verdict === 'HELD_UP' && beatsLuck(item) === null
    ? (afterPickingText(item.symbol, item.style)?.summary ?? null)
    : null
}
