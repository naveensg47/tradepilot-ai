/**
 * What a trade film shows at each candle (ADR-0206). Pure, so the player only counts candles. The
 * film moves from candle to candle, not by the clock, so nights and weekends take no time.
 */
import type { Trade } from '../api/autopilotTypes'
import type { IndexTrade } from '../api/indexesTypes'
import type { FilmCandles, FilmStep } from '../api/tradeFilmTypes'
import type { Bar, ChartLevel, ChartMarker, PlanZone } from './candles'
import { INDEX_EXIT_LABELS, indexPrice, legName, signedRupees } from './indexes'
import { hasOneTarget, stepText } from './trades'

/** Playback speeds: candles per second. */
export const FILM_SPEEDS = [2, 5, 15] as const

/** A playback speed. */
export type FilmSpeed = (typeof FILM_SPEEDS)[number]

/** How long the film rests on a candle where something was thought or done, in milliseconds. */
const REST_MS = 2_500

/** The prices of the filmed trade, whatever the account. */
export interface FilmedTrade {
  buy: boolean
  entry: number
  /** The first stop; later ones come from the steps. */
  stop: number | null
  targets: { title: string; price: number }[]
  exit: number | null
  openedAt: number
  closedAt: number
  /** The result in words, for the mark at the exit. */
  result: string
}

/** Everything on the screen at one candle. */
export interface FilmFrame {
  bars: Bar[]
  /** End of the newest candle, seconds since 1970. */
  clock: number
  levels: ChartLevel[]
  markers: ChartMarker[]
  zone: PlanZone | null
  /** Steps so far, oldest first. */
  steps: FilmStep[]
  /** Before the entry, in the trade, or after the exit. */
  phase: 'BEFORE' | 'OPEN' | 'ENDED'
  /** Points in the trade's favour at this candle; null before the entry. */
  points: number | null
  /** Points left to the stop and to the next target; null when unknown or not in the trade. */
  toStop: number | null
  toTarget: number | null
}

/** Titles of what the app thought; steps of the trade itself carry their own words. */
const TITLES: Record<Exclude<FilmStep['kind'], 'TRADE' | 'READ' | 'SECOND_LOOK'>, string> = {
  PLAN: 'The AI plans this trade and waits for its price',
  RULE: 'The strategy finds this trade',
  OPINION: 'What the AI thinks of it',
  REVIEW: 'What was learned',
}

/** Seconds since 1970. */
const at = (iso: string) => Date.parse(iso) / 1000

/**
 * The title and words of one moment.
 *
 * @param step the moment
 * @param buy whether the filmed trade is a buy, to say if a read agreed with it
 * @param openedAt when the trade opened; earlier reads are not compared with it
 */
export function stepWords(
  step: FilmStep,
  buy: boolean,
  openedAt: number,
): { title: string; text: string; thought: boolean } {
  if (step.kind === 'TRADE') {
    return { title: stepText(step.code ?? '', step.text), text: '', thought: false }
  }
  if (step.kind === 'READ') {
    const view =
      step.code === 'LONG'
        ? 'would buy'
        : step.code === 'SHORT'
          ? 'would sell'
          : 'sees no new trade'
    const against = step.code === (buy ? 'SHORT' : 'LONG') && at(step.at) >= openedAt
    return {
      title: `The AI reads the market: ${view}${against ? ', against this trade' : ''}`,
      text: step.text,
      thought: true,
    }
  }
  if (step.kind === 'SECOND_LOOK') {
    const verdict =
      step.code === 'ENTER'
        ? 'the reason still stands'
        : step.code === 'SKIP'
          ? 'the reason is gone'
          : 'no answer in time, entered as planned'
    return { title: `Second look before the entry: ${verdict}`, text: step.text, thought: true }
  }
  return { title: TITLES[step.kind], text: step.text, thought: true }
}

/** The stop a step moved to ("... 2650 to 2655."), or null for other steps. */
function movedStop(step: FilmStep): number | null {
  if (step.code !== 'STOP_MOVED') return null
  const to = / to ([\d.]*\d)\.?$/.exec(step.text)?.[1]
  return to ? Number(to) : null
}

/** First and last candle the film plays; earlier ones are its background. */
export function filmRange(film: FilmCandles): { first: number; last: number } {
  const from = at(film.from)
  const last = Math.max(0, film.candles.length - 1)
  const first = film.candles.findIndex((c) => c.time + film.candleSeconds > from)
  return { first: first < 0 ? last : first, last }
}

/** The film's candles as chart bars, made once so every frame can share them. */
export function filmBars(film: FilmCandles): Bar[] {
  return film.candles.map((c) => ({ ...c, volume: 0 }))
}

/** Start of the newest candle that began at or before a moment. */
function candleAt(bars: readonly Bar[], moment: number): number {
  let time = bars[0]?.time ?? moment
  for (const b of bars) {
    if (b.time > moment) break
    time = b.time
  }
  return time
}

/**
 * What is on the screen once a candle has ended. A candle shows only when it is complete, so the
 * film never gives away a high or low that had not happened yet.
 *
 * @param film the film
 * @param bars {@link filmBars} of it
 * @param steps its moments, oldest first
 * @param trade the trade's prices
 * @param position number of the newest candle
 */
export function filmFrame(
  film: FilmCandles,
  bars: readonly Bar[],
  steps: readonly FilmStep[],
  trade: FilmedTrade,
  position: number,
): FilmFrame {
  const shown = bars.slice(0, position + 1)
  const newest = shown.at(-1)
  // The last frame is the end of the story: the review was written after the last candle.
  const clock = newest ? newest.time + film.candleSeconds : at(film.from)
  const known = position >= bars.length - 1 ? [...steps] : steps.filter((s) => at(s.at) <= clock)
  const phase = clock < trade.openedAt ? 'BEFORE' : clock < trade.closedAt ? 'OPEN' : 'ENDED'
  const ways = trade.buy ? 1 : -1
  const stop = known.map(movedStop).findLast((s) => s != null) ?? trade.stop
  const price = phase === 'ENDED' ? trade.exit : (newest?.close ?? null)

  const levels: ChartLevel[] = []
  if (phase !== 'BEFORE') {
    levels.push({ price: trade.entry, title: 'Entry', kind: 'entry' })
    if (stop != null) levels.push({ price: stop, title: 'Stop', kind: 'stop' })
    levels.push(...trade.targets.map((t) => ({ ...t, kind: 'target' as const })))
  }
  const markers: ChartMarker[] = known
    .filter((s) => s.kind !== 'TRADE' || s.code === 'STOP_MOVED' || s.code === 'PARTIAL_EXIT')
    .map((s) => ({
      time: candleAt(shown, at(s.at)),
      kind: 'step',
      text: stepWords(s, trade.buy, trade.openedAt).title,
    }))
  if (phase !== 'BEFORE') {
    markers.push({
      time: candleAt(shown, trade.openedAt),
      kind: trade.buy ? 'long' : 'short',
      text: 'Entry',
    })
  }
  if (phase === 'ENDED') {
    markers.push({ time: candleAt(shown, trade.closedAt), kind: 'note', text: trade.result })
  }
  markers.sort((a, b) => a.time - b.time)

  const next = trade.targets.find((t) => price != null && (t.price - price) * ways > 0)
  return {
    bars: shown,
    clock,
    levels,
    markers,
    zone:
      phase === 'OPEN' && stop != null && trade.targets.length > 0
        ? {
            from: candleAt(shown, trade.openedAt),
            entry: trade.entry,
            stop,
            target1: trade.targets[0].price,
            lastTarget: trade.targets.at(-1)!.price,
          }
        : null,
    steps: known,
    phase,
    points: phase === 'BEFORE' || price == null ? null : (price - trade.entry) * ways,
    toStop: phase === 'OPEN' && stop != null && price != null ? (price - stop) * ways : null,
    toTarget: phase === 'OPEN' && next && price != null ? (next.price - price) * ways : null,
  }
}

/** The candle that ends first at or after the next moment, or null when none is left. */
export function nextStop(
  film: FilmCandles,
  steps: readonly FilmStep[],
  position: number,
): number | null {
  const ends = (i: number) => film.candles[i].time + film.candleSeconds
  if (position >= film.candles.length - 1) return null
  const step = steps.find((s) => at(s.at) > ends(position))
  if (!step) return null
  const index = film.candles.findIndex((_, i) => i > position && ends(i) >= at(step.at))
  return index < 0 ? film.candles.length - 1 : index
}

/** How long a frame stays: longer when something new is to be read. */
export function restOf(before: number, now: number, speed: FilmSpeed): number {
  return now > before ? REST_MS : 1000 / speed
}

/** A finished Delta trade for the film; null without an entry. */
export function filmedTrade(t: Trade, result: string): FilmedTrade | null {
  if (!t.openedAt || !t.closedAt || !t.entryPrice) return null
  const final = Number(t.takeProfitPrice)
  const planned = [t.plan?.target1 ?? t.target1, t.target2].map((p) => Number(p ?? NaN))
  const ways = t.direction === 'SHORT' ? -1 : 1
  const steps = hasOneTarget(t)
    ? []
    : planned.flatMap((price, i) =>
        Number.isFinite(price) && (final - price) * ways > 0
          ? [{ title: `TP${i + 1}`, price }]
          : [],
      )
  return {
    buy: t.direction === 'LONG',
    entry: Number(t.entryPrice),
    stop: Number(t.stopPrice),
    targets: [...steps, { title: steps.length ? 'TP3' : 'Target', price: final }],
    exit: t.exitPrice == null ? null : Number(t.exitPrice),
    openedAt: at(t.openedAt),
    closedAt: at(t.closedAt),
    result,
  }
}

/** An ended paper trade on an index for the film; null while it waits or runs. */
export function filmedIndexTrade(t: IndexTrade): FilmedTrade | null {
  if (!t.openedAt || !t.closedAt || t.entryIndex == null) return null
  return {
    buy: t.side === 'BUY',
    entry: t.entryIndex,
    stop: t.stopIndex,
    targets: t.targetIndex == null ? [] : [{ title: 'Target', price: t.targetIndex }],
    exit: t.exitIndex,
    openedAt: at(t.openedAt),
    closedAt: at(t.closedAt),
    result: signedRupees(t.netRupees),
  }
}

/** The moments of a paper trade, from what was stored with it. */
export function indexSteps(t: IndexTrade): FilmStep[] {
  if (!t.openedAt || !t.closedAt) return []
  const end = t.exitReason ? INDEX_EXIT_LABELS[t.exitReason] : 'Ended'
  return [
    { at: t.openedAt, kind: 'RULE', code: null, text: `${t.strategy}. ${t.reason}` },
    {
      at: t.openedAt,
      kind: 'TRADE',
      code: '',
      text: `${t.legs.map(legName).join(' + ')} with the index at ${indexPrice(t.entryIndex)}`,
    },
    {
      at: t.closedAt,
      kind: 'TRADE',
      code: '',
      text: `${end} at ${indexPrice(t.exitIndex)}: ${signedRupees(t.netRupees)} after charges`,
    },
  ]
}
