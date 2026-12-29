import type { ReplayRule, RulesReplay } from '../api/ownTradesTypes'
import { formatSignedUsd } from './money'
import { countTrades, usd } from './ownTrades'

/**
 * Plain words for the trader's own trades with the app's limits kept (ADR-0161). The wording must
 * never make the limits look like a way to profit: they change the size and number of trades, not
 * how good the entries are.
 */

type Limits = RulesReplay['limits']

/**
 * What a rule says, with the trader's own setting in it.
 *
 * @param rule which rule
 * @param limits the settings used
 */
export function ruleText(rule: ReplayRule, limits: Limits): string {
  switch (rule) {
    case 'SIZE':
      return `Risk ${limits.riskPct}% per trade, position up to ${limits.maxLeverage}× your balance`
    case 'TRADES_PER_DAY':
      return `At most ${countTrades(limits.maxTradesPerDay)} a day`
    case 'DAILY_LOSS':
      return `Stop for the day after losing ${limits.dailyLossPct}%`
    case 'LOSS_BREAK':
      return `${limits.cooldownMinutes} minute break after ${limits.lossStreak} losses in a row`
    case 'OPEN_TRADES':
      return `At most ${countTrades(limits.maxOpenPositions)} open at once`
    case 'PROTECTION':
      return 'Smaller trades after a large drop or a very good day'
  }
}

/** One rule and what it changed. */
export interface RuleChange {
  rule: ReplayRule
  text: string
  /** Trades left with this rule and those before it. */
  trades: number
  /** Result with this rule and those before it. */
  net: number
  /** Difference from the line before. */
  change: number
}

/**
 * What each rule changed when it was added to the ones before it.
 *
 * @param replay the replay
 */
export function ruleChanges(replay: RulesReplay): RuleChange[] {
  return replay.steps.map((step, i) => ({
    ...step,
    text: ruleText(step.rule, replay.limits),
    change: step.net - (i === 0 ? replay.actual.net : replay.steps[i - 1].net),
  }))
}

/**
 * The comparison in one sentence.
 *
 * @param replay the replay
 */
export function replayLine(replay: RulesReplay): string {
  const { actual, withRules } = replay
  return `with the rules, over ${countTrades(withRules.trades)}, instead of ${formatSignedUsd(actual.net)} over ${countTrades(actual.trades)}.`
}

/**
 * What the result does and does not mean.
 *
 * @param replay the replay
 */
export function replayMeaning(replay: RulesReplay): string {
  const { actual, withRules } = replay
  if (withRules.net >= 0) {
    return actual.net < 0
      ? 'Do not read this as proof that the rules make money. They only change how large and how many the trades are, and which ones are left out is partly luck.'
      : 'The rules only change how large and how many the trades are. They do not make an entry better.'
  }
  const perDollar = -withRules.net / Math.max(replay.moneyIn, 0.01)
  const share = `That is ${(100 * perDollar).toFixed(0)}% of the ${usd(replay.moneyIn)} you put in.`
  return withRules.net > actual.net
    ? `Still a loss. ${share} The rules make losses smaller, but they do not turn these entries into winners.`
    : `The rules would not have helped here. ${share}`
}

/**
 * What the replay assumes, for the reader who wants to know.
 *
 * @param replay the replay
 */
export function replayNotes(replay: RulesReplay): string[] {
  const without = replay.actual.trades - replay.ownStop
  const notes = [
    'Every trade keeps your own entry and exit. Only its size changes, or it is left out. The autopilot picks its own trades, so this does not show what it would have done.',
    'Each trade gets the full size the rules allow. One that was smaller than that becomes larger, and so does its win or loss.',
    'Your deposits and withdrawals are taken as they were.',
  ]
  if (without > 0) {
    notes.push(
      `For ${countTrades(without)} no stop was found. They are sized with your usual stop distance in that market, or only by the largest position if there is none, and keep the exit you really made.`,
    )
  }
  notes.push(
    'Not included: news pauses, weekend and holiday pauses, sleep mode, the signal score, the shared risk limit for BTC and gold, and smaller sizes after weak recent results.',
  )
  return notes
}
