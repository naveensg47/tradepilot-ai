import type { LevelCall, ReadyTrade } from '../api/insightsTypes'
import { expectLine } from './levelCalls'

/**
 * The AI's plan as something the chart can draw (ADR-0124): for each open level call the way price
 * is expected to go, and the waiting trade nearest to the price. Pure functions; the drawing itself
 * is in components/planPaths.ts.
 */

/** One corner of a path. */
export interface PathPoint {
  /** Where between the newest candle (0) and the end of the plan (1). An order, not a time. */
  at: number
  price: number
}

/** The way the AI expects price to go from here through one level. */
export interface PlanPath {
  points: PathPoint[]
  /** Index of the point where the expected move starts; what comes before is only the "if". */
  turn: number
  /** Whether the expected move goes up. */
  up: boolean
  /** What happens at the level, in two words. */
  label: string
}

/** The waiting trade drawn as a small box: entry, stop and first target. */
export interface PlanTrade {
  buy: boolean
  trigger: number
  stop: number
  target: number
}

/** Everything of the AI's plan that the chart draws. */
export interface ChartPlan {
  paths: PlanPath[]
  trade: PlanTrade | null
}

/** Where on the way the level, the top of a fake breakout and the target sit. */
const LEVEL_AT = 0.45
const FAKE_AT = 0.6
/**
 * How far past the level a fake breakout is drawn, as a share of the expected move. The AI does not
 * say how far it pokes through, so this is only a shape.
 */
const FAKE_OVERSHOOT = 0.25

/** What happens at a level, short enough to write on the chart. */
const PATH_LABELS: Readonly<Record<LevelCall['expect'], string>> = {
  TURN_BACK: 'Turns back',
  BREAK: 'Breaks through',
  FAKE_BREAK: 'Fake breakout',
}

/**
 * Whether price has reached the level of a call. The server checks closed 5-minute candles, so a
 * live price already past the level counts too.
 */
function atLevel(call: LevelCall, price: number): boolean {
  return (
    call.result === 'AT_LEVEL' ||
    (call.side === 'RESISTANCE' ? price >= Number(call.level) : price <= Number(call.level))
  )
}

/**
 * The path of one call. Before price reaches the level: from the price to the level, then on to the
 * target. Once it is there: straight to the target. Null when there is nothing left to expect
 * because price is already past the target.
 *
 * @param call an open level call
 * @param price the price now
 */
export function levelPath(call: LevelCall, price: number): PlanPath | null {
  const level = Number(call.level)
  const target = Number(call.target)
  if (![level, target, price].every((p) => Number.isFinite(p) && p > 0)) {
    return null
  }
  const up = target > level
  const start = { at: 0, price }
  const end = { at: 1, price: target }
  const label = PATH_LABELS[call.expect]
  if (atLevel(call, price)) {
    const past = up ? price >= target : price <= target
    return past ? null : { points: [start, end], turn: 0, up, label }
  }
  const reach = { at: LEVEL_AT, price: level }
  if (call.expect === 'FAKE_BREAK') {
    const poke = { at: FAKE_AT, price: level + (level - target) * FAKE_OVERSHOOT }
    return { points: [start, reach, poke, end], turn: 2, up, label }
  }
  return { points: [start, reach, end], turn: 1, up, label }
}

/**
 * The waiting trade whose trigger is nearest to the price: the one most likely to happen next.
 *
 * @param trades the trades the AI is waiting to enter
 * @param price the price now
 */
export function nextTrade(trades: readonly ReadyTrade[], price: number): ReadyTrade | undefined {
  const away = (t: ReadyTrade) => Math.abs(Number(t.triggerPrice) - price)
  return trades
    .filter((t) => [t.triggerPrice, t.stopPrice, t.target1].every((p) => Number(p) > 0))
    .reduce<ReadyTrade | undefined>(
      (best, t) => (best && away(best) <= away(t) ? best : t),
      undefined,
    )
}

/**
 * Builds what the chart draws, or null when there is nothing to draw.
 *
 * @param calls the newest open level call per side
 * @param trade the next waiting trade, if it should be drawn
 * @param price the price now
 */
export function chartPlan(
  calls: readonly LevelCall[],
  trade: ReadyTrade | undefined,
  price: number | undefined,
): ChartPlan | null {
  if (price === undefined) {
    return null
  }
  const paths = calls.flatMap((c) => levelPath(c, price) ?? [])
  if (paths.length === 0 && !trade) {
    return null
  }
  return {
    paths,
    trade: trade
      ? {
          buy: trade.direction === 'LONG',
          trigger: Number(trade.triggerPrice),
          stop: Number(trade.stopPrice),
          target: Number(trade.target1),
        }
      : null,
  }
}

/**
 * One level call as a sentence: "If price rises to 3,640: fake breakout, then down 18 points to
 * 3,622."
 *
 * @param call an open level call
 * @param price the price now
 * @param format formats a price
 */
export function pathSentence(
  call: LevelCall,
  price: number,
  format: (price: string) => string = (p) => p,
): string {
  const expected = expectLine(call)
  const then = `${expected.charAt(0).toLowerCase()}${expected.slice(1)} to ${format(call.target)}.`
  if (atLevel(call, price)) {
    return `Price has reached ${format(call.level)}: ${then}`
  }
  return `If price ${call.side === 'RESISTANCE' ? 'rises' : 'falls'} to ${format(call.level)}: ${then}`
}

/**
 * The next waiting trade as a sentence: "Waiting to buy at 3,705. Target 3,715, stop 3,697.
 * Strategy: Break and retest."
 *
 * @param t the waiting trade
 * @param format formats a price
 */
export function tradeSentence(t: ReadyTrade, format: (price: string) => string = (p) => p): string {
  const side = t.direction === 'SHORT' ? 'sell' : 'buy'
  return `Waiting to ${side} at ${format(t.triggerPrice)}. Target ${format(t.target1)}, stop ${format(t.stopPrice)}.${
    t.strategy ? ` Strategy: ${t.strategy.name}.` : ''
  }`
}
