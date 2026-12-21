import type {
  AdoptedStrategy,
  CandidateResult,
  CheckCode,
  HealthStatus,
  RobustnessReport,
  StrategyHealth,
  PlaybookResult,
  RegimeSplit,
  SearchWindow,
  SetupFamily,
  SliceStats,
  TradingStyle,
  Verdict,
} from '../api/researchTypes'
import { formatNumber } from './format'

/** Trading styles in everyday words (one list for the whole app). */
export { STYLE_LABELS } from './signals'

/** How long each style holds a trade. */
export const STYLE_HINTS: Readonly<Record<TradingStyle, string>> = {
  SCALP: 'Minutes. Small fixed targets.',
  INTRADAY: 'A few hours. Closed within the day.',
  SWING: 'A day or more. Wide stop and target.',
}

/** Setup families in everyday words. */
export const FAMILY_LABELS: Readonly<Record<SetupFamily, string>> = {
  TREND_PULLBACK: 'Buy the dip in a trend',
  BREAKOUT: 'Breakout',
  EMA_CROSS: 'Trend turn',
  MEAN_REVERSION: 'Bounce from an extreme',
  SWEEP_RECLAIM: 'Failed stop hunt',
  TREND_DIP: 'Shallow dip in a trend',
}

/** Verdicts in everyday words. */
export const VERDICT_LABELS: Readonly<Record<Verdict, string>> = {
  HELD_UP: 'Held up on new data',
  PROMISING: 'Promising, not proven yet',
  FAILED: 'Did not hold up',
}

/** Tailwind classes of each verdict badge. */
export const VERDICT_CLASS: Readonly<Record<Verdict, string>> = {
  HELD_UP: 'bg-emerald-500/15 text-emerald-300 ring-emerald-500/40',
  PROMISING: 'bg-amber-500/15 text-amber-300 ring-amber-500/40',
  FAILED: 'bg-rose-500/15 text-rose-300 ring-rose-500/40',
}

/** Candle sizes as adjectives, for example "15-minute". */
const CANDLE_WORDS: Readonly<Record<string, string>> = {
  '5m': '5-minute',
  '15m': '15-minute',
  '1h': '1-hour',
  '4h': '4-hour',
}

/** Minutes per candle size, for the time-stop sentence. */
const CANDLE_MINUTES: Readonly<Record<string, number>> = { '5m': 5, '15m': 15, '1h': 60, '4h': 240 }

/**
 * A candle size as an adjective, for example "15-minute".
 *
 * @param timeframe code such as {@code 15m}
 */
export function candleWord(timeframe: string): string {
  return CANDLE_WORDS[timeframe] ?? timeframe
}

/**
 * A duration in minutes as "45 minutes", "3 hours" or "2.5 days".
 *
 * @param minutes length in minutes
 */
export function durationWords(minutes: number): string {
  if (minutes < 60) {
    return `${minutes} minutes`
  }
  if (minutes < 48 * 60) {
    const hours = minutes / 60
    return `${formatNumber(hours, Number.isInteger(hours) ? 0 : 1)} ${hours === 1 ? 'hour' : 'hours'}`
  }
  const days = minutes / 1440
  return `${formatNumber(days, Number.isInteger(days) ? 0 : 1)} days`
}

/**
 * When the strategy enters, in one sentence.
 *
 * @param c the strategy
 */
export function entryRule(c: Pick<CandidateResult, 'family' | 'params' | 'timeframe'>): string {
  const candles = `${candleWord(c.timeframe)} candles`
  const p = c.params
  switch (c.family) {
    case 'TREND_PULLBACK':
      return (
        `In an uptrend on ${candles}, buys when price dips to the ${p.fast}-candle average and ` +
        'closes back above it. Sells the same way in a downtrend.'
      )
    case 'BREAKOUT':
      return (
        `Buys when a ${candleWord(c.timeframe)} candle closes above the highest price of the last ` +
        `${p.lookback} candles, in an uptrend. Sells breaks below the lowest price in a downtrend.`
      )
    case 'EMA_CROSS':
      return (
        `Buys when the ${p.fast}-candle average crosses above the ${p.slow}-candle average on ` +
        `${candles}. Sells when it crosses below.`
      )
    case 'MEAN_REVERSION':
      return (
        `Buys when price recovers from being oversold on ${candles}, and sells when it turns ` +
        'down from being overbought.'
      )
    case 'SWEEP_RECLAIM':
      return (
        `Buys when a ${candleWord(c.timeframe)} candle dips below the lowest price of the last ` +
        `${p.lookback} candles and closes back above it (the stop hunt failed). Sells the same ` +
        'way above the highest price.'
      )
    case 'TREND_DIP':
      return (
        `Buys when price is above its ${p.trend}-candle average and the RSI climbs back above ` +
        `${p.level} after a short dip on ${candles}. Sells the same way in a downtrend.`
      )
  }
}

/**
 * How the strategy exits, in one sentence.
 *
 * @param c the strategy
 */
export function exitRule(
  c: Pick<
    CandidateResult,
    'stopPoints' | 'targetPoints' | 'breakEvenAtR' | 'timeStopBars' | 'timeframe'
  >,
): string {
  const parts = [`Stop-loss ${points(c.stopPoints)}, take-profit ${points(c.targetPoints)}.`]
  if (c.breakEvenAtR > 0) {
    parts.push(`Stop moves to the entry once the trade is ${points(c.stopPoints)} in profit.`)
  }
  const minutes = (CANDLE_MINUTES[c.timeframe] ?? 0) * c.timeStopBars
  if (minutes > 0) {
    parts.push(`Closes after ${durationWords(minutes)} if neither is hit.`)
  }
  return parts.join(' ')
}

/**
 * Price points, for example "200 points".
 *
 * @param value points
 */
export function points(value: number): string {
  return `${formatNumber(value, Number.isInteger(value) ? 0 : 1)} points`
}

/**
 * Whole months between two times, at least 1.
 *
 * @param from ISO time
 * @param to ISO time
 */
export function monthsBetween(from: string, to: string): number {
  return Math.max(1, Math.round((Date.parse(to) - Date.parse(from)) / (30.44 * 86_400_000)))
}

/**
 * The result on one stretch of months, in one sentence for a trader.
 *
 * @param s results
 * @param riskPct risk per trade, percent
 */
export function sliceSentence(s: SliceStats, riskPct: number): string {
  if (s.trades === 0) {
    return 'No trades.'
  }
  const sign = s.returnPct > 0 ? '+' : s.returnPct < 0 ? '-' : ''
  return (
    `${s.trades} ${s.trades === 1 ? 'trade' : 'trades'}, won ${formatNumber(s.winRatePct, 0)}%, ` +
    `${sign}${formatNumber(Math.abs(s.returnPct), 1)}% on the balance at ${formatNumber(riskPct, 1)}% ` +
    'risk per trade, after fees.'
  )
}

/**
 * The headline of a strategy: what it did on the months it never saw.
 *
 * @param c the strategy
 * @param w its instrument's window
 */
export function unseenHeadline(c: CandidateResult, w: SearchWindow | undefined): string {
  const months = w ? monthsBetween(w.split, w.to) : null
  const where = months
    ? `On the last ${months} months, which it never saw`
    : 'On months it never saw'
  if (c.unseen.trades === 0) {
    return `${where}: no trades.`
  }
  const sign = c.unseen.totalR > 0 ? '+' : ''
  return (
    `${where}: ${c.unseen.trades} trades, won ${formatNumber(c.unseen.winRatePct, 0)}%, ` +
    `${sign}${formatNumber(c.unseen.totalR, 1)}R after fees.`
  )
}

/**
 * A result in R with a sign, for example "+0.35R".
 *
 * @param value R
 */
export function signedRValue(value: number): string {
  return `${value > 0 ? '+' : ''}${formatNumber(value, 2)}R`
}

/**
 * Trades per week over a stretch.
 *
 * @param trades trade count
 * @param from ISO start
 * @param to ISO end
 */
export function tradesPerWeek(trades: number, from: string, to: string): string {
  const weeks = Math.max(1, (Date.parse(to) - Date.parse(from)) / (7 * 86_400_000))
  return formatNumber(trades / weeks, 1)
}

/**
 * Candidates grouped by instrument and then style, keeping their order.
 *
 * @param candidates search results, best first within each style
 */
export function groupCandidates(
  candidates: CandidateResult[],
): Array<{ symbol: string; styles: Array<{ style: TradingStyle; items: CandidateResult[] }> }> {
  const groups: Array<{
    symbol: string
    styles: Array<{ style: TradingStyle; items: CandidateResult[] }>
  }> = []
  for (const c of candidates) {
    let g = groups.find((x) => x.symbol === c.symbol)
    if (!g) {
      g = { symbol: c.symbol, styles: [] }
      groups.push(g)
    }
    let s = g.styles.find((x) => x.style === c.style)
    if (!s) {
      s = { style: c.style, items: [] }
      g.styles.push(s)
    }
    s.items.push(c)
  }
  return groups
}

/** Market kinds in everyday words (ADR-0032). */
export const MARKET_LABELS: Readonly<Record<RegimeSplit['market'], string>> = {
  TRENDING: 'Trending',
  RANGING: 'Sideways',
  CHAOTIC: 'Choppy',
}

/**
 * How a strategy did in each kind of market, in one line, for example
 * "Trending: 40 trades, +12.3R · Sideways: 31 trades, -5.1R".
 *
 * @param splits per-market results; empty or missing for older searches
 * @returns the line, or null when there is nothing to show
 */
export function byMarketLine(splits: RegimeSplit[] | null | undefined): string | null {
  if (!splits || splits.length === 0) {
    return null
  }
  return splits
    .map(
      (s) =>
        `${MARKET_LABELS[s.market]}: ${s.trades} ${s.trades === 1 ? 'trade' : 'trades'}, ` +
        `${s.totalR > 0 ? '+' : ''}${formatNumber(s.totalR, 1)}R`,
    )
    .join(' · ')
}

/**
 * The headline of a playbook: what the parts did together on the months they never saw.
 *
 * @param p the playbook
 * @param w its instrument's window
 */
export function playbookHeadline(p: PlaybookResult, w: SearchWindow | undefined): string {
  const months = w ? monthsBetween(w.split, w.to) : null
  const where = months
    ? `Switching by market on the last ${months} months, which it never saw`
    : 'Switching by market on months it never saw'
  if (p.unseen.trades === 0) {
    return `${where}: no trades.`
  }
  const sign = p.unseen.totalR > 0 ? '+' : ''
  return (
    `${where}: ${p.unseen.trades} trades, won ${formatNumber(p.unseen.winRatePct, 0)}%, ` +
    `${sign}${formatNumber(p.unseen.totalR, 1)}R after fees.`
  )
}

/**
 * Compares a playbook with the best single strategy of the same instrument and style on the
 * unseen months, so the trader sees whether switching by market paid off.
 *
 * @param p the playbook
 * @param candidates every single strategy of the search
 * @returns a sentence, or null when there is no single strategy to compare with
 */
export function playbookVersusSingle(
  p: PlaybookResult,
  candidates: CandidateResult[],
): string | null {
  const singles = candidates.filter(
    (c) => c.symbol === p.symbol && c.style === p.style && c.verdict !== 'FAILED',
  )
  if (singles.length === 0) {
    return 'No single strategy held up for this style, so switching by market is the only option.'
  }
  const best = singles.reduce((a, b) => (b.unseen.totalR > a.unseen.totalR ? b : a))
  const diff = p.unseen.totalR - best.unseen.totalR
  const bestText = `${best.unseen.totalR > 0 ? '+' : ''}${formatNumber(best.unseen.totalR, 1)}R`
  if (Math.abs(diff) < 0.5) {
    return `About the same as the best single strategy (${bestText}) on those months.`
  }
  return diff > 0
    ? `${formatNumber(diff, 1)}R better than the best single strategy (${bestText}) on those months.`
    : `${formatNumber(-diff, 1)}R behind the best single strategy (${bestText}) on those months.`
}

/** One strategy, or one playbook's parts, as shown under "In use". */
export interface InUseItem {
  /** Key for React: the playbook id, or the adoption id. */
  key: string
  symbol: string
  style: TradingStyle
  timeframe: string
  /** The single strategy, or null for a playbook. */
  single: AdoptedStrategy | null
  trending: AdoptedStrategy | null
  ranging: AdoptedStrategy | null
  /** Any adoption id; stopping it stops the whole playbook. */
  retireId: number
  adoptedAt: string
}

/**
 * Groups adoptions into what the autopilot uses: single strategies stay as they are, the parts of
 * one playbook become one item.
 *
 * @param adopted adoptions in use
 */
export function groupInUse(adopted: AdoptedStrategy[]): InUseItem[] {
  const items: InUseItem[] = []
  for (const a of adopted) {
    if (!a.playbookId) {
      items.push({
        key: `s${a.id}`,
        symbol: a.symbol,
        style: a.style,
        timeframe: a.timeframe,
        single: a,
        trending: null,
        ranging: null,
        retireId: a.id,
        adoptedAt: a.adoptedAt,
      })
      continue
    }
    let item = items.find((i) => i.key === `p${a.playbookId}`)
    if (!item) {
      item = {
        key: `p${a.playbookId}`,
        symbol: a.symbol,
        style: a.style,
        timeframe: a.timeframe,
        single: null,
        trending: null,
        ranging: null,
        retireId: a.id,
        adoptedAt: a.adoptedAt,
      }
      items.push(item)
    }
    if (a.regime === 'TRENDING') {
      item.trending = a
    } else {
      item.ranging = a
    }
  }
  return items
}

/** Checks in everyday words (ADR-0067). */
export const CHECK_LABELS: Readonly<Record<CheckCode, string>> = {
  ENOUGH_TRADES: 'Enough trades to judge',
  UNSEEN_PROFIT: 'Made money on new months',
  STEADY_QUARTERS: 'Steady across quarters',
  STEADY_TRAINING: 'Steady while it was chosen',
  NOT_A_LUCKY_SETTING: 'Not a lucky setting',
  SURVIVES_HIGHER_COSTS: 'Still pays with higher costs',
  CONFIDENT_EDGE: 'Edge is not luck',
}

/**
 * One line on how many checks passed, for example "Passed 6 of 7 checks. Missing: enough trades
 * to judge."; null for searches made before the checks.
 *
 * @param r the checks
 */
export function checksSummary(r: RobustnessReport | null | undefined): string | null {
  if (!r || r.checks.length === 0) {
    return null
  }
  const failed = r.checks.filter((c) => !c.passed)
  const head = `Passed ${r.checks.length - failed.length} of ${r.checks.length} checks.`
  if (failed.length === 0) {
    return head
  }
  const missing = failed.map((c) => (CHECK_LABELS[c.code] ?? c.code).toLowerCase()).join(', ')
  return `${head} Missing: ${missing}.`
}

/**
 * Costs and the worst likely dip in one sentence.
 *
 * @param r the checks
 */
export function costSentence(r: RobustnessReport): string {
  return (
    `Fees, spread, slippage and funding cost ${formatNumber(r.avgCostR, 2)}R a trade on the ` +
    `new months. Shuffling the order of its trades, the worst dip to be ready for is ` +
    `-${formatNumber(r.worstLikelyDrawdownR, 1)}R.`
  )
}

/** Health statuses in everyday words. */
export const HEALTH_LABELS: Readonly<Record<HealthStatus, string>> = {
  HEALTHY: 'Still working',
  QUIET: 'Too quiet to judge',
  WEAKENING: 'Weakening',
  BROKEN: 'Stopped working',
}

/** Tailwind classes of each health badge. */
export const HEALTH_CLASS: Readonly<Record<HealthStatus, string>> = {
  HEALTHY: 'bg-emerald-500/15 text-emerald-300 ring-emerald-500/40',
  QUIET: 'bg-slate-500/15 text-slate-300 ring-slate-500/40',
  WEAKENING: 'bg-amber-500/15 text-amber-300 ring-amber-500/40',
  BROKEN: 'bg-rose-500/15 text-rose-300 ring-rose-500/40',
}

/**
 * The worst newest check of an item in use (a playbook has one per part), or null when it has not
 * been checked yet.
 *
 * @param item the strategy or playbook in use
 * @param latest newest checks of adoptions in use
 */
export function healthOf(item: InUseItem, latest: StrategyHealth[]): StrategyHealth | null {
  const ids = [item.single, item.trending, item.ranging]
    .filter((a): a is AdoptedStrategy => a != null)
    .map((a) => a.id)
  const order: HealthStatus[] = ['HEALTHY', 'QUIET', 'WEAKENING', 'BROKEN']
  let worst: StrategyHealth | null = null
  for (const h of latest) {
    if (ids.includes(h.adoptedStrategyId)) {
      if (!worst || order.indexOf(h.status) > order.indexOf(worst.status)) {
        worst = h
      }
    }
  }
  return worst
}

/** Fewer never-seen trades than this and the result is called a small sample (R18, U07). */
export const SMALL_SAMPLE_TRADES = 30

/**
 * Orders strategies by the older months only (R18, U07: the never-seen months must never be used
 * silently for ranking). Failed ones go last, because the never-seen months openly decide pass or
 * fail; inside each group the order is the same score the search chose them by on the older
 * months: average R per trade times the square root of the number of trades.
 *
 * @param items strategies or playbooks
 * @returns a new array, best first
 */
export function orderByOlderMonths<T extends { verdict: Verdict; training: SliceStats }>(
  items: readonly T[],
): T[] {
  const score = (s: SliceStats) => s.avgR * Math.sqrt(Math.max(1, s.trades))
  return [...items].sort(
    (a, b) =>
      Number(a.verdict === 'FAILED') - Number(b.verdict === 'FAILED') ||
      score(b.training) - score(a.training),
  )
}

/**
 * The facts a trader reviews before adopting (R18, U07 "explicit promotion review"), each as one
 * plain line: the months, how many never-seen trades it rests on, the worst dip, what costs took,
 * and how many checks passed.
 *
 * @param item the strategy or playbook
 * @param window its older and never-seen months, if known
 */
export function adoptionFacts(
  item: { training: SliceStats; unseen: SliceStats; robustness?: RobustnessReport | null },
  window: SearchWindow | undefined,
): string[] {
  const facts: string[] = []
  if (window) {
    facts.push(
      `Chosen on ${monthsBetween(window.from, window.split)} older months, checked on the next ${monthsBetween(window.split, window.to)} it never saw.`,
    )
  }
  const n = item.unseen.trades
  facts.push(
    n < SMALL_SAMPLE_TRADES
      ? `Only ${n} trades in the never-seen months: a small sample, so luck can play a big part.`
      : `${n} trades in the never-seen months.`,
  )
  facts.push(
    `Worst dip there: -${formatNumber(item.unseen.maxDrawdownR, 1)}R (R = the amount risked on one trade).`,
  )
  const r = item.robustness
  if (r) {
    facts.push(`Costs (fees, spread, slippage) took about ${formatNumber(r.avgCostR, 2)}R a trade.`)
    const passed = r.checks.filter((c) => c.passed).length
    facts.push(`${passed} of ${r.checks.length} trust checks passed.`)
  } else {
    facts.push('Trust checks were not run for this older search.')
  }
  return facts
}
