import { wonCount, wonShare } from './money'
import type {
  CandidateResult,
  PlaybookResult,
  Practice,
  SearchResult,
  StrategyLive,
  StrategyRecord,
  StrategySearch,
  StrategyTrial,
  TradingStyle,
  Verdict,
} from '../api/researchTypes'
import { signedDollars } from './backtest'
import { formatClock } from './discipline'
import { formatNumber } from './format'
import { FAMILY_LABELS, orderByOlderMonths } from './research'
import { RESULT_LABELS } from './venue'

/** One place for a strategy: a market and a kind of trade (ADR-0136). */
export interface Slot {
  symbol: string
  style: TradingStyle
}

/**
 * The newest finished search that looked at a slot. The daily health check searches one slot at a
 * time, so the newest search of all may not cover this one.
 *
 * @param searches searches, newest first
 * @param slot market and kind of trade
 */
export function newestSearchFor(
  searches: readonly StrategySearch[],
  slot: Slot,
): StrategySearch | null {
  const covers = <T>(list: readonly T[] | null | undefined, value: T) =>
    !list || list.length === 0 || list.includes(value)
  return (
    searches.find(
      (s) =>
        s.status === 'DONE' &&
        covers(s.request.symbols, slot.symbol) &&
        covers(s.request.styles, slot.style),
    ) ?? null
  )
}

/** What the newest search says about a slot. */
export interface SlotAdvice {
  /** Strategies that passed every check, or only looked promising. */
  heldUp: number
  promising: number
  /** One plain sentence for the empty slot. */
  text: string
}

/**
 * What to tell the trader about an empty slot: how many strategies are worth a look, and to leave
 * it empty when none is.
 *
 * @param result the newest search that covers the slot, or null when there is none
 * @param slot market and kind of trade
 */
export function slotAdvice(result: SearchResult | null | undefined, slot: Slot): SlotAdvice {
  if (!result) {
    return { heldUp: 0, promising: 0, text: 'Not searched yet.' }
  }
  const verdicts: Verdict[] = [...result.candidates, ...(result.playbooks ?? [])]
    .filter((c) => c.symbol === slot.symbol && c.style === slot.style)
    .map((c) => c.verdict)
  const heldUp = verdicts.filter((v) => v === 'HELD_UP').length
  const promising = verdicts.filter((v) => v === 'PROMISING').length
  if (heldUp > 0) {
    return { heldUp, promising, text: `${heldUp} passed every check.` }
  }
  if (promising > 0) {
    return {
      heldUp,
      promising,
      text: `${promising} looked promising, but none passed every check. Leaving this empty is safer.`,
    }
  }
  return {
    heldUp,
    promising,
    text: 'None made money after costs on new data. Best left empty.',
  }
}

/**
 * How often trades won, always with how many there were, for example "75% won (3 of 4 trades)".
 *
 * @param r closed trades (at least one) and how many made money
 */
export function wonLine(r: { trades: number; wins: number }): string {
  const total = { count: r.trades, wins: r.wins }
  return `${wonShare(total)} won (${wonCount(total)})`
}

/** Wins, trades and money of several records together. */
export function sumRecords(records: readonly StrategyRecord[]) {
  return records.reduce(
    (sum, r) => ({
      trades: sum.trades + r.trades,
      wins: sum.wins + r.wins,
      pnl: sum.pnl + r.pnl,
    }),
    { trades: 0, wins: 0, pnl: 0 },
  )
}

/**
 * Whose trades a slot's results are: the Delta account in use, never both (ADR-0153).
 *
 * @param rows live results of the slot's strategy; empty before they load
 */
export function tradesLabel(rows: readonly StrategyLive[]): string {
  const venue = rows[0]?.venue
  return venue ? `${RESULT_LABELS[venue]} trades` : 'Trades'
}

/**
 * What a slot's real trades came to, in one line, for example "75% won (3 of 4 trades), +$6.40
 * after fees. 1 running now."
 *
 * @param rows live results of the slot's strategy, or of each part of its playbook
 */
export function liveLine(rows: readonly StrategyLive[]): string {
  const sum = (pick: (r: StrategyLive) => number) => rows.reduce((n, r) => n + pick(r), 0)
  const closed = sum((r) => r.closed)
  const open = sum((r) => r.open)
  const running = open > 0 ? ` ${open} running now.` : ''
  if (closed === 0) {
    return open > 0 ? 'the first one is running now.' : 'none yet.'
  }
  return (
    `${wonLine({ trades: closed, wins: sum((r) => r.wins) })}, ` +
    `${signedDollars(sum((r) => r.pnl))} after fees.${running}`
  )
}

/**
 * What a new strategy's practice trades came to, for example "1 of 3 trades won, -0.4R after
 * costs."
 *
 * @param p its practice trades
 */
export function practiceLine(p: Practice): string {
  const running = p.open > 0 ? ` ${p.open} running now.` : ''
  if (p.closed === 0) {
    return p.open > 0 ? 'the first trade is running now.' : 'no trades yet.'
  }
  const won = `${p.wins} of ${p.closed} ${p.closed === 1 ? 'trade' : 'trades'} won`
  return `${won}, ${p.totalR > 0 ? '+' : ''}${formatNumber(p.totalR, 1)}R after costs.${running}`
}

/**
 * What happens next with a strategy on trial, and how little the trial proves.
 *
 * @param t its trial
 */
export function trialNote(t: StrategyTrial): string {
  return t.extended
    ? 'Practice lost too much, so it keeps practising. It starts by itself if it wins enough of that back.'
    : `No orders until ${formatClock(t.endsAt)}. Then it starts by itself, unless practice goes badly. ` +
        'A few days can show that something is wrong, not that the strategy is good.'
}

/** A strategy or playbook as listed on the page, with its own name (ADR-0139). */
export interface FoundStrategy {
  id: string
  name: string
  /** Its kind in everyday words, for example "Breakout". */
  kind: string
  /** The strategy, or the playbook that switches between two by market. */
  item: CandidateResult | PlaybookResult
  playbook: PlaybookResult | null
  single: CandidateResult | null
}

/**
 * Everything a search found for one market and trade type, single strategies and playbooks in one
 * list, best on the older months first and those that lost on new data last.
 *
 * @param search a finished search with its result, or null
 * @param slot market and kind of trade
 */
export function foundFor(search: StrategySearch | null | undefined, slot: Slot): FoundStrategy[] {
  const result = search?.result
  if (!result) {
    return []
  }
  const mine = (c: Slot) => c.symbol === slot.symbol && c.style === slot.style
  const singles = new Map(result.candidates.filter(mine).map((c) => [c.id, c]))
  const playbooks = new Map((result.playbooks ?? []).filter(mine).map((p) => [p.id, p]))
  return orderByOlderMonths([...singles.values(), ...playbooks.values()]).map((item) => {
    const single = singles.get(item.id) ?? null
    const kind = single ? FAMILY_LABELS[single.family] : 'Playbook, switches by market'
    return {
      id: item.id,
      name: search.names?.[item.id] ?? kind,
      kind,
      item,
      single,
      playbook: single ? null : (playbooks.get(item.id) ?? null),
    }
  })
}
