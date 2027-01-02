import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { fetchHourTrades, HOUR_TRADES_KEY, setHourTrades } from '../api/hourTradeApi'
import type { HourRule, HourTradeDay, HourTradeRule, HourTrades } from '../api/hourTradeTypes'
import { formatDay, formatWhen } from '../lib/format'
import { formatSignedUsd } from '../lib/money'

/** Each rule in plain words, with its past test. */
const RULES: Record<HourRule, { name: string; what: string; past: string }> = {
  GOLD_NIGHT_RETURN: {
    name: 'Gold night return',
    what: 'The world’s gold market pauses for an hour each night while Delta’s gold keeps moving. Just before it opens again, this trades gold back the other way, for 35 minutes at most.',
    past: 'Past test on Delta, April to December 2026: 54 of 86 won, +0.06% of the price a trade after costs, about 2 a week.',
  },
  BITCOIN_OPEN_TURN: {
    name: 'Bitcoin turn at the US open',
    what: 'When Bitcoin moved a lot in the 4 hours before the US stock market opens, this trades it back for up to 4 hours.',
    past: 'Past test: +0.14% a trade after costs in 2025 and 2026 (78 trades, half of them won), about 3 a month.',
  },
  BITCOIN_LATE_MORNING: {
    name: 'Bitcoin with the US morning',
    what: 'After a big 2-hour move in Bitcoin’s busiest hours, this goes with it for up to 4 hours.',
    past: 'Past test: about break-even in 2025 and 2026 (+0.01% a trade, 208 trades), about 2 a week.',
  },
}

/** A percentage with its sign, for example "+0.06%". */
function signedPct(value: number): string {
  const text = Math.abs(value).toFixed(2)
  return text === '0.00' ? '0.00%' : `${value > 0 ? '+' : '−'}${text}%`
}

/** Green for a gain, red for a loss. */
function tone(value: number): string {
  return value > 0 ? 'text-emerald-300' : 'text-rose-300'
}

/**
 * Trades at fixed hours on the Trades page (ADR-0209): gold's night return with its switch, and two
 * Bitcoin rules that only practise. Practice uses real prices, also for hours the app was off.
 */
export function HourTradesCard() {
  const queryClient = useQueryClient()
  const trades = useQuery({
    queryKey: HOUR_TRADES_KEY,
    queryFn: fetchHourTrades,
    refetchInterval: 60_000,
  })
  const save = useMutation({
    mutationFn: setHourTrades,
    onSuccess: (data) => queryClient.setQueryData(HOUR_TRADES_KEY, data),
  })
  const view = trades.data
  return (
    <section aria-label="Trades at fixed hours" className="surface space-y-4 p-5">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <h2 className="text-lg font-semibold">
          Trades at fixed hours
          <span className="ml-2 text-sm font-normal text-slate-400">testnet and practice only</span>
        </h2>
        {view && (
          <label className="flex items-center gap-2 text-sm">
            <input
              type="checkbox"
              role="switch"
              checked={view.enabled}
              disabled={save.isPending}
              onChange={(e) => save.mutate(e.target.checked)}
            />
            Place gold orders
          </label>
        )}
      </div>
      {save.error && (
        <p role="alert" className="text-sm text-rose-300">
          Could not save. Try again.
        </p>
      )}
      {trades.isPending && <p className="text-sm text-slate-400">Loading…</p>}
      {trades.error && <p className="text-sm text-rose-300">Could not load these trades.</p>}
      {view && (
        <ul className="divide-y divide-slate-800">
          {view.rules.map((r) => (
            <RuleRow key={r.rule} rule={r} view={view} />
          ))}
        </ul>
      )}
      {view && (
        <p className="text-xs text-slate-500">
          Practice counts from {formatDay(view.countedFrom)}, on real prices with costs. Judge a
          rule after {view.reviewAfter} trades; a few good ones can be luck.
        </p>
      )}
    </section>
  )
}

/** One rule: what it does, when it looks next, and how it is doing. */
function RuleRow({ rule: r, view }: { rule: HourTradeRule; view: HourTrades }) {
  const text = RULES[r.rule]
  const due = r.trades >= view.reviewAfter
  return (
    <li className="space-y-1 py-3 text-sm first:pt-0 last:pb-0">
      <p className="flex flex-wrap items-baseline gap-x-3">
        <span className="font-medium text-slate-100">{text.name}</span>
        <span className="text-xs text-slate-400">
          {r.ordersToo ? 'testnet orders' : 'practice only'}
        </span>
        <span className="text-slate-400 tabular-nums sm:ml-auto">Next: {formatWhen(r.next)}</span>
      </p>
      <p className="text-slate-400">{text.what}</p>
      {r.ordersToo && <Orders view={view} />}
      <p className="text-slate-200 tabular-nums">
        {r.trades === 0 ? (
          'No practice trades yet.'
        ) : (
          <>
            Practice: {r.won} of {r.trades} won,{' '}
            <span className={tone(r.totalPct)}>{signedPct(r.totalPct)}</span> in total.
            {due && <span className="text-amber-200"> Time to decide about it.</span>}
          </>
        )}
      </p>
      <details className="text-slate-400">
        <summary className="cursor-pointer">Past test and last days</summary>
        <p className="mt-2">{text.past}</p>
        <ul className="mt-2 space-y-1 tabular-nums">
          {r.latest.map((d) => (
            <DayRow key={d.at} day={d} />
          ))}
        </ul>
      </details>
    </li>
  )
}

/** The gold rule's own testnet trades, or why none start. */
function Orders({ view }: { view: HourTrades }) {
  return (
    <>
      {!view.enabled && (
        <p className="text-amber-200">
          {view.parkedItself
            ? `It stopped placing orders after losing ${view.parkAtR} times what one trade risks. Switch it on to try again.`
            : 'No orders are placed; it only practises.'}
        </p>
      )}
      <p className="text-slate-200 tabular-nums">
        {view.closed === 0
          ? 'No closed testnet trades yet.'
          : `Testnet: ${view.won} of ${view.closed} won (${formatSignedUsd(view.money)}).`}
        {view.note && <span className="text-slate-400"> Last check: {view.note}</span>}
      </p>
    </>
  )
}

/** One finished day: the move it saw and what its trade made. */
function DayRow({ day: d }: { day: HourTradeDay }) {
  return (
    <li className="flex flex-wrap gap-x-3">
      <span>{formatWhen(d.at)}</span>
      <span>moved {signedPct(d.movePct)}</span>
      {d.resultPct === null ? (
        <span>no trade, too small</span>
      ) : (
        <span>
          {d.direction === 'LONG' ? 'buy' : 'sell'}{' '}
          <span className={tone(d.resultPct)}>{signedPct(d.resultPct)}</span>
        </span>
      )}
    </li>
  )
}
