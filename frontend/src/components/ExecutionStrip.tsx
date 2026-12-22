import type { Trade } from '../api/autopilotTypes'
import { currentStop, finalTarget } from '../lib/trades'
import { formatPriceToTick } from '../lib/format'
import { positionDistances } from '../lib/positionQuote'

export function ExecutionStrip({
  trade,
  last,
  tick,
}: {
  trade: Trade
  last: number | null
  tick?: string
}) {
  const open = trade.status === 'OPEN'
  const stop = currentStop(trade)
  const distances =
    open && trade.plan?.stage !== 'EXITING'
      ? positionDistances(trade.direction, Number(stop), Number(finalTarget(trade)), last)
      : null
  const levels = [
    ['Filled contracts', trade.filledContracts + ' / ' + trade.contracts],
    [
      open ? 'Fill' : 'Planned entry',
      formatPriceToTick(open ? trade.entryPrice : trade.plannedEntry, tick),
    ],
    ['Current stop', formatPriceToTick(stop, tick)],
    ['Take-profit', formatPriceToTick(finalTarget(trade), tick)],
  ]
  return (
    <section
      aria-label="Execution monitor"
      className="border-b border-slate-800 px-3 py-2 text-xs tabular-nums"
    >
      <dl className="grid grid-cols-2 gap-2 sm:grid-cols-4">
        {levels.map(([label, value]) => (
          <div key={label}>
            <dt className="text-slate-400">{label}</dt>
            <dd className="font-mono">{value}</dd>
          </div>
        ))}
      </dl>
      {distances && last != null ? (
        <div className="mt-2">
          <div className="flex flex-wrap justify-between gap-2">
            <span className="text-rose-300">
              Stop · {formatPriceToTick(String(distances.toStop), tick)} pts
            </span>
            <span>Last {formatPriceToTick(String(last), tick)}</span>
            <span className="text-emerald-300">
              TP · {formatPriceToTick(String(distances.toTarget), tick)} pts
            </span>
          </div>
          <div className="relative my-2 h-1 bg-gradient-to-r from-rose-500 via-slate-600 to-emerald-400">
            <div
              className="absolute -top-1 h-3 w-1 -translate-x-1/2 bg-white"
              style={{ left: distances.percent + '%' }}
            />
          </div>
          {(distances.toStop <= 0 || distances.toTarget <= 0) && (
            <p className="text-amber-200">
              Last price at or beyond a level · verify execution in Positions
            </p>
          )}
        </div>
      ) : (
        <p className="mt-2 text-slate-400">
          {!open
            ? 'Waiting for entry'
            : trade.plan?.stage === 'EXITING'
              ? 'Exit in progress'
              : 'Live distance unavailable'}
        </p>
      )}
    </section>
  )
}
