import { RangeStrip } from './RangeStrip'
import { useQuery } from '@tanstack/react-query'
import { fetchMarketRadar } from '../api/marketApi'
import { assetName } from '../lib/decisions'
import { useInstruments } from '../hooks/useInstruments'
import { formatPriceToTick } from '../lib/format'
import { framesLine, setupTitle, trustLine } from '../lib/radar'

/**
 * The market radar (R15, ADR-0086): setups the chart reader sees on 1m, 3m and 5m for one market,
 * each listed once with the sizes that show it, and every gap spelled out. Information only: the
 * autopilot does not trade from it. Refreshed every 30 seconds, like the backend's own reading.
 */
export function MarketRadarCard({ symbol }: { symbol: string }) {
  const radars = useQuery({
    queryKey: ['market', 'radar'],
    queryFn: fetchMarketRadar,
    refetchInterval: 30_000,
  })
  const tick = useInstruments()[symbol]?.tickSize
  const radar = radars.data?.find((r) => r.symbol === symbol)
  return (
    <section aria-label={`Market radar, ${assetName(symbol)}`} className="surface p-4">
      <div className="flex flex-wrap items-baseline justify-between gap-2">
        <h2 className="card-title">Fast-chart radar · {assetName(symbol)}</h2>
        <span className="text-xs text-slate-500">
          Developing setups · the autopilot does not trade it
        </span>
      </div>
      {radars.isPending && <p className="mt-2 text-sm text-slate-400">Loading…</p>}
      {radars.error && <p className="mt-2 text-sm text-rose-300">Could not load the radar.</p>}
      {radars.data && !radar && (
        <p className="mt-2 text-sm text-slate-400">The radar does not read this market.</p>
      )}
      {radar && !radars.error && (
        <div className="mt-3 space-y-3">
          <p className="text-sm text-slate-300">{trustLine(radar)}</p>
          <RangeStrip range={radar.range} />
          {radar.setups.length === 0 ? (
            <p className="text-sm text-slate-400">No setup on 1m, 3m or 5m right now.</p>
          ) : (
            <ul className="space-y-2">
              {radar.setups.map((s) => (
                <li
                  key={`${s.direction}-${s.kind}`}
                  className="rounded-lg border border-slate-800 bg-slate-950/40 p-3"
                >
                  <div className="flex flex-wrap items-baseline justify-between gap-2">
                    <span
                      className={`text-sm font-semibold ${s.direction === 'LONG' ? 'text-emerald-300' : 'text-rose-300'}`}
                    >
                      {setupTitle(s)}
                    </span>
                    <span className="text-xs text-slate-400">{framesLine(s.timeframes)}</span>
                  </div>
                  <p className="mt-1 text-sm text-slate-300">{s.reason}</p>
                  <p className="mt-1 text-xs tabular-nums text-slate-400">
                    Stop {formatPriceToTick(s.stop, tick)}
                    {s.target
                      ? ` · Next level ${formatPriceToTick(s.target, tick)}`
                      : ' · Clear path'}
                  </p>
                </li>
              ))}
            </ul>
          )}
          <dl className="grid gap-2 sm:grid-cols-3">
            {radar.frames.map((f) => (
              <div key={f.timeframe} className="rounded-lg bg-slate-950/40 p-2">
                <dt className="text-xs font-medium text-slate-400">
                  {f.timeframe}
                  {f.timeframe === '3m' && ' (built from 1m)'}
                </dt>
                <dd className="text-sm text-slate-200">
                  {f.readable ? f.structure || 'Read' : 'Not read'}
                  <span className="text-xs text-slate-500"> · {f.bars} closed bars</span>
                </dd>
                {f.missing.map((m) => (
                  <dd key={m} className="mt-1 text-xs text-amber-300">
                    Missing: {m}
                  </dd>
                ))}
              </div>
            ))}
          </dl>
        </div>
      )}
    </section>
  )
}
