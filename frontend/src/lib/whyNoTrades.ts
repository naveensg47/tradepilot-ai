import type { WhyNoTrades } from '../api/autopilotTypes'
import { assetName } from './decisions'

/** Short plain label of each candle-close result (SkipReason, or SIGNAL). */
export const RESULT_LABELS: Readonly<Record<string, string>> = {
  SIGNAL: 'Trade idea passed every chart rule',
  NO_CODE_SETUP: 'No setup on the chart (AI not asked)',
  MARKET_CLOSED: 'Real market closed (weekend)',
  REGIME_CHAOTIC: 'Market too jumpy',
  INSUFFICIENT_HISTORY: 'Still loading price history',
  AI_UNAVAILABLE: 'AI offline or daily AI budget used up',
  NO_SETUP: 'AI said no to the setup',
  LOW_CONVICTION: 'AI not sure enough',
  COUNTER_TREND: 'Against the trend',
  LOW_REWARD_TO_RISK: 'Too little profit for the risk',
  SIZE_TOO_SMALL: 'Too small for the risk budget',
  INSTRUMENT_UNAVAILABLE: 'Contract details not loaded',
  PLAYBOOK_STANDS_ASIDE: 'Playbook has nothing for this market (AI not asked)',
}

/** Short plain label of each discipline veto (VetoCode), plus ALLOWED. */
export const CHECK_LABELS: Readonly<Record<string, string>> = {
  ALLOWED: 'Passed the safety checks',
  KILLED: 'Kill switch on',
  LOCKED_FOR_DAY: 'Locked for the day',
  PAUSED: 'Paused',
  BLACKOUT: 'Big news nearby',
  COOLDOWN: 'Break after losses',
  MAX_OPEN_POSITIONS: 'Too many trades open',
  ALREADY_IN_TRADE: 'Already in a trade on this market',
  LOW_SCORE: 'Checklist score too low',
  STALE_DECISION: 'Signal came too late (slow AI answer)',
  NO_LIVE_PRICE: 'No live price at that moment',
}

/** One reason with how often it happened. */
export interface ReasonCount {
  label: string
  count: number
}

/**
 * The candle closes of one instrument grouped by result, largest first.
 *
 * @param view the report
 * @param symbol instrument symbol
 */
export function resultsOf(view: WhyNoTrades, symbol: string): ReasonCount[] {
  return view.outcomes
    .filter((o) => o.symbol === symbol)
    .sort((a, b) => b.count - a.count)
    .map((o) => ({ label: RESULT_LABELS[o.result] ?? o.result, count: o.count }))
}

/**
 * The one thing to fix first, in plain words, or null when nothing blocks trading.
 *
 * @param view the report
 */
export function firstBlocker(view: WhyNoTrades): string | null {
  if (view.exchangeBlocker && view.tradingMode === 'EXCHANGE') {
    return `Orders cannot reach Delta: ${view.exchangeBlocker}`
  }
  const allowed = view.checks.ALLOWED ?? 0
  const signals = view.outcomes
    .filter((o) => o.result === 'SIGNAL')
    .reduce((n, o) => n + o.count, 0)
  if (signals > 0 && allowed === 0) {
    const top = Object.entries(view.checks).sort((a, b) => b[1] - a[1])[0]
    return top
      ? `Trade ideas were found but the safety checks stopped them: ${CHECK_LABELS[top[0]] ?? top[0]}.`
      : null
  }
  if (allowed > 0 && view.tradingMode === 'PAPER') {
    return 'Trades passed every check but went to practice mode. Choose "Delta testnet" under Where trades go to send real testnet orders.'
  }
  const aiDown = view.outcomes
    .filter((o) => o.result === 'AI_UNAVAILABLE')
    .reduce((n, o) => n + o.count, 0)
  if (aiDown > 0 && signals === 0) {
    return 'The AI was not available for some setups (no key, or the daily AI budget ran out).'
  }
  return null
}

/**
 * Headline of the report, for example "Bitcoin: 864 candles checked, 3 trade ideas".
 *
 * @param view the report
 * @param symbol instrument symbol
 */
export function headline(view: WhyNoTrades, symbol: string): string {
  const rows = view.outcomes.filter((o) => o.symbol === symbol)
  const total = rows.reduce((n, o) => n + o.count, 0)
  const ideas = rows.filter((o) => o.result === 'SIGNAL').reduce((n, o) => n + o.count, 0)
  const style = view.styles[symbol]
  const styleText = style ? ` (${style.charAt(0)}${style.slice(1).toLowerCase()})` : ''
  return `${assetName(symbol)}${styleText}: ${total} candle${total === 1 ? '' : 's'} checked, ${ideas} trade idea${ideas === 1 ? '' : 's'}`
}
