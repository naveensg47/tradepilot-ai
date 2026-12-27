import type {
  DecisionSummary,
  MarketRegime,
  SignalStatus,
  TrackerEvent,
  TradeDirection,
} from '../api/insightsTypes'
import type { ChartTimeframe } from '../api/types'
import { bucketStart, type ChartLevel, type ChartMarker } from './candles'
import { instrumentName } from './instruments'

/** Everyday word for each regime: how the price has been moving. */
export const REGIME_LABELS: Readonly<Record<MarketRegime, string>> = {
  TRENDING_UP: 'Rising',
  TRENDING_DOWN: 'Falling',
  RANGING: 'Sideways',
  CHAOTIC: 'Jumpy',
}

/**
 * Why the AI did not trade, in words a beginner understands (SkipReason in the signal module).
 * The exact code and detail stay in the Details section.
 */
export const SKIP_LABELS: Readonly<Record<string, string>> = {
  MARKET_CLOSED: 'The real market is closed (weekend or holiday), so it stayed out.',
  NO_CODE_SETUP: 'No setup on the chart, so the AI was not asked.',
  INSUFFICIENT_HISTORY: 'Still collecting price history.',
  REGIME_CHAOTIC: 'The market is too jumpy right now, so it stayed out.',
  MARKET_QUIET:
    'Market is quiet right now (outside London and New York hours), so the scalp waited.',
  BIG_PICTURE_DISAGREES:
    'The bigger trend (1 hour and 4 hour charts) did not agree, so the scalp was skipped. The AI was not asked.',
  AI_UNAVAILABLE: 'The AI was offline, so no trade was considered.',
  NO_SETUP: 'No good trade right now.',
  LOW_CONVICTION: 'A possible trade, but not convincing enough.',
  COUNTER_TREND: 'The trade would go against the main direction of the market.',
  LOW_REWARD_TO_RISK: 'The possible profit was too small for the risk.',
  TARGET_BELOW_COSTS:
    'Even the furthest target was too close to pay the trading fees and spread, so it was skipped.',
  SIZE_TOO_SMALL: 'The trade was too small for the account size.',
  INSTRUMENT_UNAVAILABLE: 'Could not load the contract details from the exchange.',
  PLAYBOOK_STANDS_ASIDE:
    'Your playbook has no strategy for this kind of market, so it stood aside. The AI was not asked.',
  ORDER_FLOW_AGAINST:
    'The other side was pushing hard right then (most of the last 3 minutes of trading went their way), so the entry waited.',
  LATE_CLOSE:
    'This candle came in late (after a restart or a slow feed), so its prices were old. It was not read; the next candle is.',
  REASON_GONE:
    'The price reached this waiting trade, but the AI looked again and the reason for the trade was gone.',
  MARKET_TAKEN:
    'One of your strategies signalled, but another trade was already running on this market.',
  ON_TRIAL:
    'One of your new strategies signalled. It is still on trial, so this was practice, without an order.',
}

/**
 * Everyday name of an instrument, for example "Bitcoin" for BTCUSD; "Gold" for both gold contracts
 * (the contract detail stays in Details). An unknown symbol is shown as it is.
 *
 * @param symbol exchange symbol
 */
export function assetName(symbol: string): string {
  const name = instrumentName(symbol)
  return name ? name.replace(/ \(.*\)$/, '') : symbol
}

/**
 * What the AI did, in one word: "Buy", "Sell" or "No trade".
 *
 * @param d the decision
 */
export function decisionTitle(d: DecisionSummary): string {
  if (d.outcome === 'SIGNAL') {
    return d.direction === 'SHORT' ? 'Sell' : 'Buy'
  }
  return 'No trade'
}

/** "Long" or "Short", or an empty string (used on chart markers and in Details). */
export function directionLabel(direction: TradeDirection | null): string {
  return direction === 'LONG' ? 'Long' : direction === 'SHORT' ? 'Short' : ''
}

/**
 * The one line a trader reads first. For a trade: where to get in, where the loss is cut and where
 * profit is taken, for example "Buy Bitcoin at 67,000. Stop-loss 66,500. Take profit 67,500 to
 * 68,500." For no trade: the reason in everyday words.
 *
 * @param d the decision
 * @param price formats a price for display (rounded to the instrument's tick)
 */
export function plainHeadline(d: DecisionSummary, price: (value: string | null) => string): string {
  if (d.outcome === 'SIGNAL') {
    const action = `${decisionTitle(d)} ${assetName(d.symbol)} at ${price(d.entry)}.`
    const profit =
      d.target3 && d.target3 !== d.target1
        ? `${price(d.target1)} to ${price(d.target3)}`
        : price(d.target1)
    return `${action} Stop-loss ${price(d.stop)}. Take profit ${profit}.`
  }
  return skipLabel(d)
}

/**
 * Why a decision was skipped, in plain words. "AI unavailable" has several causes; the two a trader
 * can act on (the daily AI budget ran out, no AI key) get their own sentence (ADR-0025).
 *
 * @param d the decision; `headline` carries the skip detail when the AI was not asked
 */
export function skipLabel(d: Pick<DecisionSummary, 'skipReason' | 'headline'>): string {
  if (d.skipReason === 'AI_UNAVAILABLE') {
    if (d.headline?.startsWith('AI_REQUEST_BLOCKED:')) {
      if (d.headline.startsWith('AI_REQUEST_BLOCKED: Invalid AI'))
        return 'Request blocked locally. Check the AI model, effort and token settings.'
      return 'Repeated provider rejections paused this AI route for five minutes. No request was sent on this route.'
    }
    if (d.headline?.startsWith('AI_ERROR: Claude API error 400')) {
      const hint = d.headline.match(
        /^AI_ERROR: Claude API error 400 [(](billing|output schema|input length|model|token limit)[)]$/,
      )?.[1]
      return (
        'The provider rejected the AI request (HTTP 400). ' +
        (hint ? 'Check ' + hint + '.' : 'No market verdict was returned.')
      )
    }
    if (d.headline?.startsWith('AI_BUDGET_EXHAUSTED')) {
      return 'The daily AI budget was used up, so no trade was considered.'
    }
    if (d.headline?.startsWith('AI_DISABLED')) {
      return 'No AI key is set up, so no trade was considered.'
    }
  }
  return d.skipReason ? (SKIP_LABELS[d.skipReason] ?? 'No trade.') : 'No trade.'
}

/** Colour of a result line: green for a gain, red for a loss, neutral otherwise. */
export type ResultTone = 'gain' | 'loss' | 'neutral'

/** Tailwind text colour for each result tone. */
export const RESULT_TONE_CLASS: Readonly<Record<ResultTone, string>> = {
  gain: 'text-emerald-300',
  loss: 'text-rose-300',
  neutral: 'text-slate-300',
}

/**
 * How a trade turned out, in everyday words and money, for example "Stop-loss hit · lost $49.80".
 * The result in R stays in Details ({@link signalOutcome}).
 *
 * @param status tracker state, or null for no trade
 * @param resultUsd money won or lost once closed
 * @returns text and tone, or null when there was no trade
 */
export function plainResult(
  status: SignalStatus | null,
  resultUsd: string | null,
): { text: string; tone: ResultTone } | null {
  if (!status) {
    return null
  }
  switch (status) {
    case 'NEW':
      return { text: 'Waiting for the price to reach the entry', tone: 'neutral' }
    case 'ACTIVE':
      return { text: 'Trade is open', tone: 'neutral' }
    case 'EXPIRED':
      return { text: 'Price never reached the entry, so no trade', tone: 'neutral' }
  }
  const how: Record<'STOPPED' | 'TARGET_HIT' | 'TIMED_OUT', string> = {
    STOPPED: 'Stop-loss hit',
    TARGET_HIT: 'All profit targets hit',
    TIMED_OUT: 'Closed after the time limit',
  }
  const money = Number(resultUsd)
  if (resultUsd == null || !Number.isFinite(money)) {
    return { text: how[status], tone: 'neutral' }
  }
  if (money === 0) {
    return { text: `${how[status]} · broke even`, tone: 'neutral' }
  }
  const amount = formatUsd(Math.abs(money))
  return money > 0
    ? { text: `${how[status]} · won ${amount}`, tone: 'gain' }
    : { text: `${how[status]} · lost ${amount}`, tone: 'loss' }
}

/**
 * Formats a dollar amount, for example "$1,234.50".
 *
 * @param value amount in USD
 */
export function formatUsd(value: number): string {
  return new Intl.NumberFormat('en-US', { style: 'currency', currency: 'USD' }).format(value)
}

/**
 * How sure the AI was, in a word (conviction 1-5).
 *
 * @param conviction AI conviction, or null
 */
export function confidenceLabel(conviction: number | null): string | null {
  const words = ['Very low', 'Low', 'Medium', 'High', 'Very high']
  return conviction == null ? null : (words[conviction - 1] ?? null)
}

/**
 * Chart markers for decisions: an arrow for each signal and, when asked, a small dot for each
 * skipped candle. Each marker sits on the candle the decision was about, bucketed to the chart's
 * timeframe (a 1h decision on a 4h chart marks the 4h candle that contains it).
 *
 * @param decisions decisions of one symbol
 * @param timeframe chart timeframe
 * @param includeSkipped also mark skipped candles
 */
export function decisionMarkers(
  decisions: readonly DecisionSummary[],
  timeframe: ChartTimeframe,
  includeSkipped: boolean,
): ChartMarker[] {
  return decisions
    .filter((d) => d.outcome === 'SIGNAL' || includeSkipped)
    .map((d) => ({
      time: bucketStart(Date.parse(d.candleOpenTime) / 1000, timeframe),
      kind: d.outcome === 'SIGNAL' ? (d.direction === 'SHORT' ? 'short' : 'long') : 'skip',
      // Shown in the chart legend when the pointer is on the candle, so it can be a sentence.
      text:
        d.outcome === 'SIGNAL'
          ? `AI ${d.direction === 'SHORT' ? 'sell' : 'buy'} call #${d.id}${d.aiSummary ? `: ${d.aiSummary}` : ''}`
          : `AI: no trade${d.aiSummary ? `. ${d.aiSummary}` : ''}`,
    }))
}

/**
 * Entry, stop and target lines of a signal, labelled for the chart. Empty for a skipped decision.
 *
 * @param d the decision
 */
export function decisionLevels(d: DecisionSummary): ChartLevel[] {
  const lines: [string | null, string, ChartLevel['kind']][] = [
    [d.entry, 'Entry', 'entry'],
    [d.stop, 'Stop', 'stop'],
    [d.target1, 'T1', 'target'],
    [d.target2, 'T2', 'target'],
    [d.target3, 'T3', 'target'],
  ]
  return lines
    .filter(([price]) => price != null && Number.isFinite(Number(price)))
    .map(([price, title, kind]) => ({ price: Number(price), title: `${title} #${d.id}`, kind }))
}

/** Label of each tracker state, used with the result in R in Details. */
export const SIGNAL_STATUS_LABELS: Readonly<Record<SignalStatus, string>> = {
  NEW: 'Waiting for entry',
  ACTIVE: 'Active',
  EXPIRED: 'Expired (entry not reached)',
  STOPPED: 'Stopped',
  TARGET_HIT: 'Target 3 hit',
  TIMED_OUT: 'Timed out',
}

/** Plain-words label of each tracker step. */
export const TRACKER_EVENT_LABELS: Readonly<Record<TrackerEvent['type'], string>> = {
  ACTIVATED: 'Entry reached',
  TARGET1: 'Target 1 reached',
  TARGET2: 'Target 2 reached',
  TARGET3: 'Target 3 reached',
  STOPPED: 'Stop hit',
  EXPIRED: 'Expired',
  TIMED_OUT: 'Time stop',
}

/**
 * An R value for display, two decimals with a sign (R09: results are stored to six decimals). For
 * example "0.333333" becomes "+0.33R".
 *
 * @param value R as a decimal string
 */
export function formatR(value: string): string {
  const r = Math.round(Number(value) * 100) / 100
  return `${r > 0 ? '+' : ''}${r}R`
}

/**
 * Short outcome of a signal's paper trade, for example "Stopped · -1R" or "Active".
 *
 * @param status tracker state, or null for a skip
 * @param resultR result in R once closed
 * @returns the text, or null for a skip
 */
export function signalOutcome(status: SignalStatus | null, resultR: string | null): string | null {
  if (!status) {
    return null
  }
  const label = SIGNAL_STATUS_LABELS[status]
  if (resultR == null || status === 'EXPIRED') {
    return label
  }
  return `${label} · ${formatR(resultR)}`
}
