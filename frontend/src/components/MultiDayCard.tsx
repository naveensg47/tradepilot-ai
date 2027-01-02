import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { fetchMultiDay, setMultiDay } from '../api/multiDayApi'
import type { MultiDayMarket } from '../api/multiDayTypes'
import { useInstruments } from '../hooks/useInstruments'
import { assetName } from '../lib/decisions'
import { formatPriceToTick } from '../lib/format'
import { MULTI_DAY_KEY } from '../lib/strategyKeys'

/** Says which markets may also start a trade at weekends and on holidays (ADR-0207); empty for none. */
function weekendLine(markets: readonly MultiDayMarket[]): string {
  const names = markets.filter((m) => m.startsInPauses).map((m) => assetName(m.symbol))
  return names.length === 0
    ? ''
    : `${names.join(' and ')} trades may also start at weekends and on holidays. `
}

/**
 * Multi-day breakouts on the Trades page (ADR-0130, ADR-0145): a switch, the prices each market waits for and
 * why nothing started. The trades themselves are in the list above, named "5-day breakout".
 */
export function MultiDayCard() {
  const queryClient = useQueryClient()
  const multiDay = useQuery({
    queryKey: MULTI_DAY_KEY,
    queryFn: fetchMultiDay,
    refetchInterval: 60_000,
  })
  const save = useMutation({
    mutationFn: setMultiDay,
    onSuccess: (data) => queryClient.setQueryData(MULTI_DAY_KEY, data),
  })
  const view = multiDay.data
  return (
    <section aria-label="Multi-day trades" className="surface space-y-4 p-5">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <h2 className="text-lg font-semibold">
          Multi-day trades
          <span className="ml-2 text-sm font-normal text-slate-400">testnet only</span>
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
            Start new ones
          </label>
        )}
      </div>
      <p className="text-sm text-slate-400">
        When an hour closes beyond the 5-day high or low, in the direction of the 50-day trend, the
        autopilot joins that move. A win pays about twice what a loss costs. It holds until the
        target or the stop is reached, usually about three days.
        {view?.maxOpen === 1 &&
          ' Only one runs at a time, so the other market stays free for other trades.'}{' '}
        {weekendLine(view?.markets ?? [])}A start missed because the app was off is joined up to a
        day later, if the move still runs. They are listed with your other trades as &ldquo;5-day
        breakout&rdquo;.
      </p>
      {save.error && (
        <p role="alert" className="text-sm text-rose-300">
          Could not save. Try again.
        </p>
      )}
      {multiDay.isPending && <p className="text-sm text-slate-400">Loading…</p>}
      {multiDay.error && (
        <p className="text-sm text-rose-300">Could not load the multi-day trades.</p>
      )}
      {view && !view.enabled && (
        <p className="text-sm text-slate-400">
          Switched off. A trade that is already running keeps its stop and target.
        </p>
      )}
      {view?.enabled && (
        <ul className="divide-y divide-slate-800">
          {view.markets.map((m) => (
            <MarketRow key={m.symbol} market={m} />
          ))}
        </ul>
      )}
      <details className="text-sm text-slate-400">
        <summary className="cursor-pointer">How did it do on past prices?</summary>
        <p className="mt-2">
          It won 43 in 100 of 208 trades on Bitcoin (3 years) and gold (2 years). After costs it
          made about 23% of the amount risked per trade. Up to 8 losses came in a row, so judge it
          after 30 trades or more, not after a few. Gold rose strongly in those years, which helped,
          and on 10 other coins the profit was small (about 5%). Trading both markets, expect one or
          two trades a week.
        </p>
      </details>
    </section>
  )
}

/** One market: the prices it waits for, and what the newest hourly check found. */
function MarketRow({ market }: { market: MultiDayMarket }) {
  const tick = useInstruments()[market.symbol]?.tickSize
  const price = (value: number) => formatPriceToTick(String(value), tick)
  return (
    <li className="flex flex-wrap items-baseline gap-x-4 gap-y-1 py-2 text-sm">
      <span className="font-medium">{assetName(market.symbol)}</span>
      {market.buyAbove !== null && market.sellBelow !== null && (
        <span className="text-slate-300 tabular-nums">
          Buys above {price(market.buyAbove)} · Sells below {price(market.sellBelow)}
        </span>
      )}
      <span className="text-xs text-slate-500">
        {market.note ?? 'First check at the next full hour.'}
      </span>
    </li>
  )
}
