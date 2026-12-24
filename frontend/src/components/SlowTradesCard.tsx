import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { fetchSlowTrades, setSlowTrades } from '../api/slowTradesApi'
import type { SlowTrade, SlowTrades } from '../api/slowTradesTypes'
import { useInstruments } from '../hooks/useInstruments'
import { useNow } from '../hooks/useNow'
import { whenText } from '../lib/dateFilter'
import { assetName } from '../lib/decisions'
import { formatPriceToTick } from '../lib/format'
import { pointsTone, signedPoints } from '../lib/scorecard'
import { SideBadge } from './SideBadge'

/** Query key of the slow practice trades. */
const SLOW_KEY = ['autopilot', 'slow-trades'] as const

/** Finished trades listed; the totals always count all of them. */
const LISTED = 10

/**
 * Slow practice trades on the Trades page (ADR-0130): what the slower multi-day rule would have
 * done on new prices, with a switch. No order is ever sent for them, and the card says so.
 */
export function SlowTradesCard() {
  const queryClient = useQueryClient()
  const slow = useQuery({
    queryKey: SLOW_KEY,
    queryFn: fetchSlowTrades,
    refetchInterval: 60_000,
  })
  const save = useMutation({
    mutationFn: setSlowTrades,
    onSuccess: (data) => queryClient.setQueryData(SLOW_KEY, data),
  })
  return (
    <section aria-label="Slow practice trades" className="surface space-y-4 p-5">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <h2 className="text-lg font-semibold">
          Slow practice trades
          <span className="ml-2 text-sm font-normal text-slate-400">no orders sent</span>
        </h2>
        {slow.data && (
          <label className="flex items-center gap-2 text-sm">
            <input
              type="checkbox"
              role="switch"
              checked={slow.data.enabled}
              disabled={save.isPending}
              onChange={(e) => save.mutate(e.target.checked)}
            />
            Start new ones
          </label>
        )}
      </div>
      <p className="text-sm text-slate-400">
        When the price closes beyond its 5-day high or low, this follows the move for several days,
        with a wide stop and a nearer target. It is a test beside the autopilot&apos;s own trades.
      </p>
      {save.error && (
        <p role="alert" className="text-sm text-rose-300">
          Could not save. Try again.
        </p>
      )}
      {slow.isPending && <p className="text-sm text-slate-400">Loading…</p>}
      {slow.error && <p className="text-sm text-rose-300">Could not load the practice trades.</p>}
      {slow.data && <SlowTradesBody view={slow.data} />}
      <details className="text-sm text-slate-400">
        <summary className="cursor-pointer">How did it do on past prices?</summary>
        <p className="mt-2">
          It won 71 of 94 trades on Bitcoin (3 years) and gold (8 months). A loss costs about twice
          what a win brings, so the profit was small: about 8% of the amount risked per trade, after
          costs. That is too few trades to rule out luck, which is why it only practises for now.
          Expect about one trade a week.
        </p>
      </details>
    </section>
  )
}

/** The record, the open trades and the newest finished ones. */
function SlowTradesBody({ view }: { view: SlowTrades }) {
  const now = useNow(60_000)
  const open = view.trades.filter((t) => t.status === 'OPEN')
  const finished = view.trades.filter((t) => t.status !== 'OPEN')
  return (
    <div className="space-y-3">
      {view.closed > 0 && <p className="text-sm">{recordText(view)}</p>}
      {view.trades.length === 0 && (
        <p className="text-sm text-slate-400">
          {view.enabled
            ? 'No trade yet. The first one starts at the next 5-day high or low.'
            : 'Switched off, and no trade was made.'}
        </p>
      )}
      {!view.enabled && open.length > 0 && (
        <p className="text-sm text-slate-400">
          Switched off. The open trade is still followed to its end.
        </p>
      )}
      {open.length + finished.length > 0 && (
        <ul className="divide-y divide-slate-800">
          {[...open, ...finished.slice(0, LISTED)].map((t) => (
            <SlowTradeRow key={t.id} trade={t} now={now} />
          ))}
        </ul>
      )}
    </div>
  )
}

/** The record in words, for example "3 of 4 finished trades won, +0.5 times the amount risked". */
function recordText(view: SlowTrades): string {
  const sign = view.totalR < 0 ? '−' : '+'
  const total = Math.abs(view.totalR).toFixed(2)
  return `${view.won} of ${view.closed} finished trades won. In total ${sign}${total} times the amount risked on one trade, after costs.`
}

/** One trade: its plan, and where it stands or how it ended. */
function SlowTradeRow({ trade, now }: { trade: SlowTrade; now: number }) {
  const tick = useInstruments()[trade.symbol]?.tickSize
  const price = (value: number) => formatPriceToTick(String(value), tick)
  const points = trade.status === 'OPEN' ? openPoints(trade) : trade.resultPoints
  return (
    <li className="flex flex-wrap items-center gap-x-4 gap-y-1 py-2 text-sm">
      <SideBadge sell={trade.direction === 'SHORT'} />
      <span className="font-medium">{assetName(trade.symbol)}</span>
      <span className="text-slate-400 tabular-nums">
        Entry {price(trade.entry)} · Stop {price(trade.stop)} · Target {price(trade.target)}
      </span>
      <span className="ml-auto text-right">
        <span className={`tabular-nums ${pointsTone(points)}`}>{signedPoints(points)}</span>
        <span className="ml-2 text-xs text-slate-500">{stateText(trade, now)}</span>
      </span>
    </li>
  )
}

/** Points an open trade is ahead or behind at the newest hourly price, before costs. */
function openPoints(trade: SlowTrade): number | null {
  if (trade.lastPrice === null) return null
  return (trade.lastPrice - trade.entry) * (trade.direction === 'LONG' ? 1 : -1)
}

/** Where a trade stands, in words. */
function stateText(trade: SlowTrade, now: number): string {
  if (trade.status === 'OPEN') return `Open, price checked ${whenText(trade.checkedAt, now)}`
  const end = trade.status === 'TARGET' ? 'Reached its target' : 'Stopped out'
  return `${end}, ${whenText(trade.closedAt, now)}`
}
