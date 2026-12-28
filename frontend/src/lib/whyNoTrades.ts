import type { WhyNoTrades } from '../api/autopilotTypes'
import type { DecisionSummary, MarketClosure } from '../api/insightsTypes'
import { assetName } from './decisions'
import { closureLines } from './quietMarkets'

/** Short plain label of each candle-close result (SkipReason, or SIGNAL). */
export const RESULT_LABELS: Readonly<Record<string, string>> = {
  SIGNAL: 'Trade idea passed every chart rule',
  NO_CODE_SETUP: 'No setup on the chart (AI not asked)',
  MARKET_CLOSED: 'Real market closed (weekend or holiday)',
  REGIME_CHAOTIC: 'Market too jumpy',
  MARKET_QUIET: 'Market is quiet right now (outside London/New York hours)',
  BIG_PICTURE_DISAGREES: 'Against the big picture (1h and 4h trend)',
  INSUFFICIENT_HISTORY: 'Still loading price history',
  AI_UNAVAILABLE: 'AI offline or daily AI budget used up',
  NO_SETUP: 'AI said no to the setup',
  LOW_CONVICTION: 'AI not sure enough',
  COUNTER_TREND: 'Against the trend',
  LOW_REWARD_TO_RISK: 'Too little profit for the risk',
  TARGET_BELOW_COSTS: 'Targets too small to beat costs',
  SIZE_TOO_SMALL: 'Too small for the risk budget',
  INSTRUMENT_UNAVAILABLE: 'Contract details not loaded',
  PLAYBOOK_STANDS_ASIDE: 'Playbook has nothing for this market (AI not asked)',
  ORDER_FLOW_AGAINST: 'The other side was in control of trading',
  LATE_CLOSE: 'Candle came in late, prices too old to read',
  REASON_GONE: 'Waiting trade skipped: its reason was gone when the price came',
  MARKET_TAKEN: 'Your strategy signalled while another trade was running',
  ON_TRIAL: 'Your new strategy is on trial (practice only)',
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
  SHARED_RISK: 'Same bet as an open trade (shared risk used up)',
  EXCHANGE_NOT_VERIFIED: 'Waiting for the app to finish checking Delta',
  RISK_TOO_SMALL: 'Risk left after your limits rounds to 0%',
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
    const most = Math.max(0, ...Object.values(view.checks))
    const top = Object.entries(view.checks).filter(([, count]) => count === most)
    if (top.length === 0) {
      return null
    }
    const found = signals === 1 ? '1 trade idea was found' : `${signals} trade ideas were found`
    const why = top.map(([code]) => CHECK_LABELS[code] ?? code).join('; ')
    const hint =
      view.checks.LOW_SCORE === most
        ? ' Your minimum signal score is under Settings › Discipline.'
        : ''
    return `${found}, but the safety checks stopped ${signals === 1 ? 'it' : 'them'}: ${why}.${hint}`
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

/** Skip reasons that describe the market right now rather than one candle's chart. */
const NOW_REASONS: ReadonlySet<string> = new Set(['MARKET_QUIET', 'BIG_PICTURE_DISAGREES'])

/**
 * What holds a market back right now: it is closed, or its newest decision says so, or null when nothing does
 * (ADR-0033). For example "Market is quiet right now (outside London and New York hours). Scalps
 * wait for busy hours; London opens in 5 h".
 *
 * @param decisions recent decisions, newest first
 * @param symbol instrument symbol
 * @param closures the markets closed now
 */
export function rightNow(
  decisions: readonly DecisionSummary[],
  symbol: string,
  closures: readonly MarketClosure[] = [],
): string | null {
  const closed = closures.filter((c) => c.symbol === symbol)
  if (closed.length > 0) {
    return closureLines(closed)[0]
  }
  const latest = decisions.find((d) => d.symbol === symbol)
  if (!latest?.skipReason || !NOW_REASONS.has(latest.skipReason)) {
    return null
  }
  return latest.headline ?? RESULT_LABELS[latest.skipReason] ?? null
}
