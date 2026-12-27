import type {
  Habit,
  HabitKey,
  HistoryFileKind,
  OwnTradeLine,
  OwnTradesReport,
  OwnTradesSplit,
  OwnTradesTotals,
} from '../api/ownTradesTypes'
import type { EquityPoint } from '../api/reportsTypes'
import { formatSignedUsd } from './money'

/**
 * Plain words for the analysis of the trader's own trades (ADR-0160). The server sends numbers and
 * keys; every sentence is made here. Pure functions, so the wording is tested.
 */

/** Names of the files, as Delta's Transaction Logs call them, and what each adds. */
export const FILE_KINDS: { kind: HistoryFileKind; title: string; adds: string }[] = [
  { kind: 'FILLS', title: 'Fill History', adds: 'your trades (always needed)' },
  { kind: 'ORDERS', title: 'Order History', adds: 'which trades had a stop' },
  { kind: 'ASSETS', title: 'Asset History', adds: 'your balance and liquidation fees' },
]

/** Short names of the habits, used on cards and on single trades. */
export const HABIT_TITLES: Record<HabitKey, string> = {
  FEES: 'Paying a lot in fees',
  BIG_LOSSES: 'Losses bigger than wins',
  LIQUIDATED: 'Closed by force',
  NO_STOP: 'No stop-loss',
  QUICK_RETURN: 'Back in within 15 minutes of a loss',
  BIGGER_AFTER_LOSS: 'Bigger trade after a loss',
  ADDED_WHILE_LOSING: 'Adding to a losing trade',
  AFTER_LOSSES: 'Going on after 3 losses in a day',
  MANY_TRADES: 'More than 5 trades in a day',
}

/** One thing to do about each habit. */
const HABIT_RULES: Record<HabitKey, string> = {
  FEES: 'Trade less often and smaller. Fees depend on the size of the position, not on your balance.',
  BIG_LOSSES: 'Place the stop so that a loss is no larger than what you usually win.',
  LIQUIDATED: 'Use a smaller position, so your stop is reached long before Delta closes the trade.',
  NO_STOP: 'Set the stop together with the entry.',
  QUICK_RETURN: 'After a loss, wait at least 15 minutes.',
  BIGGER_AFTER_LOSS: 'Keep the size the same or smaller after a loss.',
  ADDED_WHILE_LOSING: 'Decide the full size before you enter, and only add when you are ahead.',
  AFTER_LOSSES: 'Stop for the day after 3 losses.',
  MANY_TRADES: 'Set a limit of trades per day before you start.',
}

/** Dollars without a sign: "$1,234.50". */
export function usd(value: number): string {
  return formatSignedUsd(Math.abs(value)).replace('+', '')
}

/** "1 trade", "5 trades". */
export function countTrades(count: number): string {
  return `${count} trade${count === 1 ? '' : 's'}`
}

/**
 * The result in one sentence.
 *
 * @param totals the main numbers
 */
export function resultLine(totals: OwnTradesTotals): string {
  const price =
    totals.gross >= 0 ? `made ${usd(totals.gross)} on price` : `lost ${usd(totals.gross)} on price`
  return `after all costs, over ${countTrades(totals.trades)}. You ${price} and paid ${usd(totals.fees)} in fees.`
}

/**
 * Share of trades that must win for wins and losses of this size to cancel out, in percent.
 *
 * @param totals the main numbers
 */
export function breakEvenWinPct(totals: OwnTradesTotals): number | null {
  if (totals.averageWin == null || totals.averageLoss == null) return null
  const loss = Math.abs(totals.averageLoss)
  return (100 * loss) / (totals.averageWin + loss)
}

/** What a habit card says. */
export interface HabitText {
  title: string
  /** What the cost is, next to the amount. */
  costLabel: string
  /** The numbers behind it. */
  fact: string
  rule: string
}

/**
 * The words for a costly habit.
 *
 * @param habit what the check found
 * @param totals the main numbers
 */
export function habitText(habit: Habit, totals: OwnTradesTotals): HabitText {
  const text = { title: HABIT_TITLES[habit.key], rule: HABIT_RULES[habit.key] }
  if (habit.key === 'FEES') {
    const share =
      totals.typicalFeePct == null
        ? ''
        : ` A typical trade paid ${totals.typicalFeePct.toFixed(1)}% of your balance, whether it won or lost.`
    return {
      ...text,
      costLabel: 'paid in fees',
      fact: `That is ${usd(habit.average ?? 0)} per trade.${share}`,
    }
  }
  if (habit.key === 'BIG_LOSSES') {
    const needed = breakEvenWinPct(totals)
    const won = (100 * totals.wins) / totals.trades
    return {
      ...text,
      costLabel: 'lost beyond the size of an average win',
      fact:
        `Your average loss was ${usd(habit.average ?? 0)} and your average win ${usd(habit.averageOthers ?? 0)}. ` +
        `At those sizes you need to win ${needed?.toFixed(0)}% of your trades. You won ${won.toFixed(0)}%.`,
    }
  }
  const compared =
    habit.averageOthers == null
      ? ''
      : ` Your other trades averaged ${formatSignedUsd(habit.averageOthers)}.`
  const chance = habit.couldBeChance
    ? ' The gap is small for this many trades, so it could also be chance.'
    : ''
  return {
    ...text,
    costLabel: `lost on ${countTrades(habit.trades)}`,
    fact: `Average ${formatSignedUsd(habit.average)} each.${compared}${chance}`,
  }
}

/**
 * One line for a habit that did not cost money or could not be judged.
 *
 * @param habit what the check found
 */
export function quietHabitLine(habit: Habit): string {
  switch (habit.finding) {
    case 'NOT_CHECKED':
      return habit.key === 'NO_STOP' ? 'Add Order History to check this.' : 'Could not be checked.'
    case 'TOO_FEW':
      return habit.trades === 0
        ? 'Too few trades to say.'
        : `Only ${countTrades(habit.trades)}, too few to compare.`
    default:
      if (habit.key === 'FEES') return 'Fees took less than a fifth of what your winners made.'
      if (habit.key === 'BIG_LOSSES') return 'Your average loss is no larger than your average win.'
      return habit.trades === 0
        ? 'Never happened.'
        : `${countTrades(habit.trades)}, but they did not do clearly worse than your others.`
  }
}

/** Names of the splits, in the order of their tabs. */
export const SPLITS: { key: OwnTradesSplit; label: string; note: string }[] = [
  { key: 'MARKET', label: 'Market', note: 'Each market you traded.' },
  { key: 'SIDE', label: 'Buys and sells', note: 'Trades that bet on a rise or on a fall.' },
  { key: 'HOUR', label: 'Time of day', note: 'When the trade was opened, Indian time.' },
  { key: 'WEEKDAY', label: 'Weekday', note: 'The day the trade was opened, Indian time.' },
  { key: 'HELD', label: 'Time held', note: 'From the first entry until all of it was closed.' },
  {
    key: 'SIZE',
    label: 'Size',
    note: 'Value of the position against your balance at that moment.',
  },
]

const WEEKDAYS = [
  'Monday',
  'Tuesday',
  'Wednesday',
  'Thursday',
  'Friday',
  'Saturday',
  'Sunday',
] as const

/** Names of the "time held" groups by their upper end in minutes. */
const HELD_LABELS: Record<string, string> = {
  M0005: 'Under 5 minutes',
  M0015: '5 to 15 minutes',
  M0060: '15 minutes to 1 hour',
  M0240: '1 to 4 hours',
  M1440: '4 hours to a day',
  M9999: 'Longer than a day',
}

/** Names of the size groups by their upper end. */
const SIZE_LABELS: Record<string, string> = {
  X0005: 'Under 5 times your balance',
  X0010: '5 to 10 times',
  X0025: '10 to 25 times',
  X0050: '25 to 50 times',
  X0100: '50 to 100 times',
  X9999: 'Over 100 times',
}

/**
 * The name of a group in a split; an unknown key is shown as it is.
 *
 * @param split which split
 * @param key the server's key, for example H08 or M0015
 */
export function groupLabel(split: OwnTradesSplit, key: string): string {
  switch (split) {
    case 'SIDE':
      return { LONG: 'Buys', SHORT: 'Sells' }[key] ?? key
    case 'HOUR': {
      const from = Number(key.slice(1))
      const hour = (h: number) => `${String(h).padStart(2, '0')}:00`
      return `${hour(from)} to ${hour((from + 4) % 24)}`
    }
    case 'WEEKDAY':
      return WEEKDAYS[Number(key.slice(1)) - 1] ?? key
    case 'HELD':
      return HELD_LABELS[key] ?? key
    case 'SIZE':
      return SIZE_LABELS[key] ?? key
    default:
      return key
  }
}

/**
 * The running result in the order the trades ended.
 *
 * @param trades finished trades in any order
 */
export function runningResult(trades: readonly OwnTradeLine[]): EquityPoint[] {
  const byEnd = trades.toSorted((a, b) => Date.parse(a.closedAt) - Date.parse(b.closedAt))
  let sum = 0
  return byEnd.map((trade, i) => {
    sum += trade.net
    return { at: trade.closedAt, tradeId: i + 1, cumulativePnl: sum }
  })
}

/** Smallest difference from the account, in dollars, that is worth a warning. */
const DIFFERENCE_WORTH_SAYING = 1

/**
 * Things the trader must know before trusting the numbers, most serious first.
 *
 * @param report the report
 */
export function cautions(report: OwnTradesReport): string[] {
  const lines: string[] = []
  const difference = report.accountDifference
  if (difference != null && Math.abs(difference) >= DIFFERENCE_WORTH_SAYING) {
    lines.push(
      `These results differ from your account by ${usd(difference)}, so do not rely on them. ` +
        'The files may start in the middle of a trade or cover different days. Download all three for the same, longer period.',
    )
  }
  if (report.stillOpen.length > 0) {
    lines.push(
      `Your last trade on ${report.stillOpen.join(', ')} was still open when the file ends. It is not counted.`,
    )
  }
  if (report.skipped.length > 0) {
    lines.push(`Not counted, because they are not futures: ${report.skipped.join(', ')}.`)
  }
  return lines
}
