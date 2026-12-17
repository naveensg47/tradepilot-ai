import { useQuery } from '@tanstack/react-query'
import { fetchOrderFlow } from '../api/marketApi'
import { assetName } from '../lib/decisions'
import { controlLabel, controlTone, effectLine, windowLine } from '../lib/orderFlow'

/**
 * The buyers vs sellers meter (ADR-0079): who is pushing a market right now, from the real
 * market's last few minutes of trades. A long only waits when sellers are clearly in control, and
 * a short when buyers are. Refreshed every 3 seconds, like the backend's own reading.
 */
export function BuyersSellersMeter({ symbol }: { symbol: string }) {
  const flows = useQuery({
    queryKey: ['market', 'order-flow'],
    queryFn: fetchOrderFlow,
    refetchInterval: 3_000,
  })
  const flow = flows.data?.find((f) => f.symbol === symbol)
  return (
    <section
      aria-label={`Buyers vs sellers, ${assetName(symbol)}`}
      className="rounded-xl border border-slate-800 bg-slate-900/60 p-4"
    >
      <div className="flex flex-wrap items-baseline justify-between gap-2">
        <h2 className="text-sm font-medium text-slate-400">
          Buyers vs sellers · {assetName(symbol)}
        </h2>
        {flow && (
          <span className={`text-sm font-semibold ${controlTone(flow)}`}>{controlLabel(flow)}</span>
        )}
      </div>
      {flows.isPending && <p className="mt-2 text-sm text-slate-400">Loading…</p>}
      {flows.error && <p className="mt-2 text-sm text-rose-300">Could not load the meter.</p>}
      {flows.data && !flow && (
        <p className="mt-2 text-sm text-slate-400">No trades read yet for this market.</p>
      )}
      {flow && (
        <div className="mt-3 space-y-2">
          <div className="flex justify-between text-sm font-medium tabular-nums">
            <span className="text-emerald-300">Buyers {flow.buyPercent}%</span>
            <span className="text-rose-300">Sellers {flow.sellPercent}%</span>
          </div>
          <div
            className="relative flex h-3 overflow-hidden rounded-full bg-slate-800"
            role="meter"
            aria-valuemin={0}
            aria-valuemax={100}
            aria-valuenow={flow.buyPercent}
            aria-label="Buyers' share of trading"
          >
            <div className="bg-emerald-500/80" style={{ width: `${flow.buyPercent}%` }} />
            <div className="flex-1 bg-rose-500/80" />
            {/* Marks where a side takes control, so the trader sees how close it is. */}
            <div
              className="absolute inset-y-0 w-px bg-slate-200/70"
              style={{ left: `${flow.controlPercent}%` }}
            />
            <div
              className="absolute inset-y-0 w-px bg-slate-200/70"
              style={{ left: `${100 - flow.controlPercent}%` }}
            />
          </div>
          <p className="text-sm text-slate-300">{effectLine(flow)}</p>
          <p className="text-xs text-slate-500">{windowLine(flow)}</p>
        </div>
      )}
    </section>
  )
}
