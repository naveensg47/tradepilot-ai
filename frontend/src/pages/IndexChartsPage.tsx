import { useMemo, useState } from 'react'
import type { IndexInterval } from '../api/indexesTypes'
import { CandleChart } from '../components/CandleChart'
import { MarketSwitch } from '../components/indexes/MarketSwitch'
import { LoadError } from '../components/indexes/Notice'
import { Plan, TradeRow } from '../components/indexes/TradeRow'
import { PageTabs } from '../components/PageTabs'
import { WorkspaceTitle } from '../components/Workspace'
import { useIndexCandles, useIndexState, useRecentIndexTrades } from '../hooks/useIndexes'
import { useIndexMarket } from '../hooks/useIndexMarket'
import { useNow } from '../hooks/useNow'
import { ZERODHA_CHARTS_TABS } from '../lib/areas'
import { formatWhen } from '../lib/format'
import {
  indexBars,
  indexLevels,
  indexName,
  indexPrice,
  minutesLate,
  signedIndexPoints,
  signedPct,
  tradeLines,
  tradeMarkers,
} from '../lib/indexes'
import { moneyTone } from '../lib/money'

/** Candle sizes, smallest first. */
const INTERVALS: readonly { key: IndexInterval; label: string }[] = [
  { key: '1m', label: '1m' },
  { key: '5m', label: '5m' },
  { key: '15m', label: '15m' },
  { key: '1h', label: '1h' },
  { key: '1d', label: '1D' },
]

/** Averages drawn when switched on. */
const AVERAGES = [20, 50]
/** Trades listed under the chart. */
const LISTED = 12

/**
 * Charts of the Zerodha account (/zerodha/charts, ADR-0199): candles of Nifty or Sensex with the
 * day's marks and the paper trades drawn in. Choosing a trade below the chart draws its entry, stop
 * and target and shows its plan.
 */
export function IndexChartsPage() {
  const now = useNow(5_000)
  const [market, setMarket] = useIndexMarket()
  const [interval, setInterval] = useState<IndexInterval>('5m')
  const [marks, setMarks] = useState(true)
  const [averages, setAverages] = useState(false)
  const [picked, setPicked] = useState<string | null>(null)
  const state = useIndexState(market)
  const candles = useIndexCandles(market, interval)
  const all = useRecentIndexTrades()
  const s = state.data
  const trades = useMemo(
    () => (all.data ?? []).filter((t) => t.market === market),
    [all.data, market],
  )
  const bars = useMemo(() => indexBars(candles.data?.candles ?? []), [candles.data])
  // The chosen trade, otherwise the newest one that is running.
  const shown = trades.find((t) => t.id === picked) ?? trades.find((t) => t.state === 'OPEN')
  const levels = useMemo(
    () => [...tradeLines(shown), ...(marks ? indexLevels(s) : [])],
    [shown, marks, s],
  )
  const markers = useMemo(() => tradeMarkers(trades, bars), [trades, bars])
  const late = s && minutesLate(s, now)
  return (
    <div className="space-y-4">
      <WorkspaceTitle area="Zerodha" title="Charts">
        <MarketSwitch value={market} onChange={setMarket} />
      </WorkspaceTitle>
      <PageTabs label="Charts" tabs={ZERODHA_CHARTS_TABS} />
      <p className="flex flex-wrap items-baseline gap-x-4 gap-y-1 tabular-nums">
        <strong className="quote-number">{indexPrice(s?.last)}</strong>
        {s?.changePoints != null && (
          <span className={`font-semibold ${moneyTone(s.changePoints)}`}>
            {signedIndexPoints(s.changePoints)} ({signedPct(s.changePct)})
          </span>
        )}
        {s?.at && (
          <span className={`text-xs ${late ? 'text-amber-300' : 'text-slate-400'}`}>
            {late
              ? `Price is ${late} min late. Live prices need Kite.`
              : `${s.open ? 'Price' : 'Market closed, last price'} of ${formatWhen(s.at, now)}`}
          </span>
        )}
      </p>
      <section aria-label={`${indexName(market)} chart`} className="surface space-y-3 p-3 sm:p-4">
        <div className="flex flex-wrap items-center gap-3">
          <div role="group" aria-label="Candle size" className="segments">
            {INTERVALS.map((i) => (
              <button
                key={i.key}
                type="button"
                aria-pressed={i.key === interval}
                onClick={() => setInterval(i.key)}
              >
                {i.label}
              </button>
            ))}
          </div>
          <Toggle on={marks} onChange={setMarks} label="Key prices" />
          <Toggle on={averages} onChange={setAverages} label="Averages (20, 50)" />
        </div>
        {candles.isPending && <p className="p-8 text-center text-slate-400">Loading candles…</p>}
        {candles.isError && !candles.data && <LoadError what="the candles" />}
        {candles.data && bars.length === 0 && (
          <p className="p-8 text-center text-slate-400">No candles of this size right now.</p>
        )}
        {bars.length > 0 && (
          <CandleChart
            bars={bars}
            tickSize="0.05"
            showVolume={false}
            emas={averages ? AVERAGES : []}
            levels={levels}
            markers={markers}
            resetKey={`${market}-${interval}`}
            title={`${indexName(market)} · ${interval === '1d' ? '1D' : interval}`}
          />
        )}
      </section>
      <div className="grid items-start gap-4 lg:grid-cols-[minmax(0,2fr)_minmax(0,1fr)]">
        <section aria-label="Trades on this chart" className="surface p-4">
          <h2 className="card-title mb-2">Trades on this chart</h2>
          {all.isError && !all.data && <LoadError what="the trades" />}
          {all.data && trades.length === 0 && (
            <p className="text-sm text-slate-400">No {indexName(market)} trade yet.</p>
          )}
          {shown && <Plan trade={shown} />}
          <ul className="divide-y divide-slate-800/80">
            {trades.slice(0, LISTED).map((t) => (
              <TradeRow
                key={t.id}
                trade={t}
                selected={t.id === shown?.id}
                onSelect={() => setPicked(t.id)}
              />
            ))}
          </ul>
        </section>
        <section aria-label="Key prices" className="surface p-4">
          <h2 className="card-title mb-2">Key prices</h2>
          <KeyPrices state={s} />
        </section>
      </div>
    </div>
  )
}

/** The day's marks from high to low, with the distance from the price now. */
function KeyPrices({ state }: { state: Parameters<typeof indexLevels>[0] }) {
  const last = state?.last
  const levels = [...indexLevels(state)].sort((a, b) => b.price - a.price)
  if (last == null || levels.length === 0) {
    return <p className="text-sm text-slate-400">No prices yet.</p>
  }
  return (
    <ul className="divide-y divide-slate-800/80 text-sm tabular-nums">
      {levels.map((l) => (
        <li key={l.title} title={l.note} className="flex items-baseline gap-3 py-2">
          <span className="text-slate-300">{l.title}</span>
          <span className="ml-auto font-medium">{indexPrice(l.price)}</span>
          <span className="w-14 text-right text-xs text-slate-400">
            {signedIndexPoints(l.price - last)}
          </span>
        </li>
      ))}
    </ul>
  )
}

/** A small on/off button for one layer of the chart. */
function Toggle({
  on,
  onChange,
  label,
}: {
  on: boolean
  onChange: (on: boolean) => void
  label: string
}) {
  return (
    <button
      type="button"
      aria-pressed={on}
      onClick={() => onChange(!on)}
      className={`rounded-md border px-2.5 py-1 text-xs ${
        on ? 'border-slate-500 text-slate-100' : 'border-slate-800 text-slate-400'
      }`}
    >
      {label}
    </button>
  )
}
