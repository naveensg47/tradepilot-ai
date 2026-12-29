import { useQuery } from '@tanstack/react-query'
import { fetchCandles } from '../api/marketApi'
import { toBars } from '../lib/candles'
import { planPath } from '../lib/planPath'
import { PlanDetails } from './PlanWatch'
import { StrategyLine } from './StrategyLine'
import type { ReadyTrade } from '../api/insightsTypes'
import { useNow } from '../hooks/useNow'
import { readyPoints, readyTargets } from '../lib/chartLevels'
import { formatPriceToTick, formatTimeLeft } from '../lib/format'

/** Props of {@link ReadyTradesPanel}. */
interface ReadyTradesPanelProps {
  trades: readonly ReadyTrade[]
  tickSize?: string
}

/**
 * "Waiting trades": the trades the AI has planned but not entered, the same ones drawn as dashed
 * lines on the chart. Each says where it fires, its stop and targets, how many points it needs,
 * when it expires, and the AI's reason. Hidden when there are none.
 */
export function ReadyTradesPanel({ trades, tickSize }: ReadyTradesPanelProps) {
  const now = useNow(5000)
  const symbol = trades[0]?.symbol
  const history = useQuery({
    queryKey: ['market', 'candles', symbol, '5m', 500],
    queryFn: () => fetchCandles(symbol, '5m', 500),
    enabled: !!symbol,
    refetchInterval: 60000,
  })
  const bars = history.data && !history.error ? toBars(history.data) : []
  if (trades.length === 0) {
    return null
  }
  const price = (p: string) => formatPriceToTick(p, tickSize)
  return (
    <section aria-label="Waiting trades" className="surface p-4">
      <h2 className="card-title">
        Waiting trades{' '}
        <span className="font-normal text-slate-400">
          · candle touches do not confirm fills or cancellations
        </span>
      </h2>
      <ul className="mt-3 grid gap-3 ">
        {trades.map((t) => {
          const sell = t.direction === 'SHORT'
          return (
            <li
              key={t.id}
              className={`rounded-lg border-l-4 bg-slate-950/50 p-3 text-sm ${
                sell ? 'border-rose-500' : 'border-emerald-500'
              }`}
            >
              <div className="flex flex-wrap items-baseline justify-between gap-2">
                <p className="font-semibold">
                  <span className={sell ? 'text-rose-300' : 'text-emerald-300'}>
                    {sell ? 'Sell' : 'Buy'}
                  </span>{' '}
                  at {price(t.triggerPrice)}
                </p>
                <span className="text-xs text-slate-400">
                  Expires {formatTimeLeft(t.expiresAt, now)}
                </span>
              </div>
              <p className="mt-1 font-mono text-xs text-slate-300 tabular-nums">
                Stop {price(t.stopPrice)} · Targets {readyTargets(t).map(price).join(' / ')} ·{' '}
                {Math.round(readyPoints(t) * 10) / 10} pts to TP1
              </p>
              <StrategyLine strategy={t.strategy} className="mt-1" />
              <p className="mt-1 text-slate-400">{t.reason}</p>
              <p className="mt-2 border-t border-slate-800 pt-2 text-xs text-cyan-200">
                Closed 5m bars ·{' '}
                {t.symbol === symbol && history.data && !history.error
                  ? planPath(t, bars, now)
                  : 'Path unavailable'}
              </p>
              <PlanDetails trade={t} />
            </li>
          )
        })}
      </ul>
    </section>
  )
}
