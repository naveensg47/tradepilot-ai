import { PageTabs } from '../components/PageTabs'
import { CHARTS_TABS } from '../lib/areas'
import { WorkspaceTitle } from '../components/Workspace'
import { useMemo, useState } from 'react'
import { Link } from 'react-router'
import { BuyersSellersMeter } from '../components/BuyersSellersMeter'
import { MarketRadarCard } from '../components/MarketRadarCard'
import { CandleChart } from '../components/CandleChart'
import { LiveTradesStrip } from '../components/LiveTradesStrip'
import { PriceCard } from '../components/PriceCard'
import { useSharedLivePrices } from '../hooks/useSharedLivePrices'
import { useChartBars } from '../hooks/useChartBars'
import { useInstruments } from '../hooks/useInstruments'
import { useLiveTrades } from '../hooks/useLiveTrades'
import { useNow } from '../hooks/useNow'
import { instrumentName } from '../lib/instruments'
import { liveTradesLevels, liveTradeZone } from '../lib/liveTrade'

/**
 * Markets (/markets): live price cards for every followed instrument and a 5-minute candle chart
 * of the selected one. The chart opens with the last day of candles and then moves with live
 * prices, with every running trade of that instrument on it (ADR-0159); "Open chart" leads to Instrument detail with the full tools.
 */
export function MarketsPage() {
  const { book, status, loadError } = useSharedLivePrices()
  const instruments = useInstruments()
  const now = useNow()
  const symbols = status?.symbols.filter((symbol) => book[symbol]) ?? Object.keys(book)
  const [chosen, setChosen] = useState<string>()
  const selected = chosen && book[chosen] ? chosen : symbols[0]

  return (
    <div className="space-y-6">
      <WorkspaceTitle area="Prices and charts" title="Markets" />
      <PageTabs label="Charts" tabs={CHARTS_TABS} />

      {loadError && symbols.length === 0 && (
        <p className="rounded-lg border border-rose-800 bg-rose-950/40 p-4 text-rose-200">
          Cannot reach the backend. Is it running on port 8080? ({loadError.message})
        </p>
      )}
      {!loadError && symbols.length === 0 && (
        <p className="text-slate-400">Waiting for the first prices…</p>
      )}

      <div className="quote-grid grid gap-4">
        {symbols.map((symbol) => (
          <PriceCard
            key={symbol}
            state={book[symbol]}
            selected={symbol === selected}
            onSelect={setChosen}
            nowMillis={now}
            tickSize={instruments[symbol]?.tickSize}
          />
        ))}
      </div>

      {selected && <MiniChart symbol={selected} tickSize={instruments[selected]?.tickSize} />}
      {selected && <BuyersSellersMeter symbol={selected} />}
      {selected && <MarketRadarCard symbol={selected} />}
    </div>
  )
}

/**
 * The Markets page chart: last 288 five-minute candles (one day) plus the live candle, and the
 * running trades with their entry, stop, targets and result now.
 */
function MiniChart({ symbol, tickSize }: { symbol: string; tickSize?: string }) {
  const { book } = useSharedLivePrices()
  const { bars, error } = useChartBars(symbol, '5m', book[symbol]?.ticker, 288)
  const live = useLiveTrades(symbol)
  const levels = useMemo(() => liveTradesLevels(live.trades), [live.trades])
  const zone = useMemo(() => (live.main ? liveTradeZone(live.main, '5m') : null), [live.main])
  return (
    <section className="surface p-4">
      <div className="mb-2 flex items-center justify-between">
        <h2 className="card-title">
          {symbol} {instrumentName(symbol) ? `(${instrumentName(symbol)})` : ''} · 5m candles, last
          24 h + live
        </h2>
        <Link to={`/markets/${symbol}`} className="text-sm text-sky-300 hover:underline">
          Open chart →
        </Link>
      </div>
      {error && <p className="text-sm text-rose-300">Could not load candles: {error.message}</p>}
      {live.unavailable && (
        <p role="alert" className="mb-2 text-sm text-amber-300">
          Position update unavailable · trade lines hidden. Verify on Delta.
        </p>
      )}
      <CandleChart
        bars={bars}
        tickSize={tickSize}
        levels={levels}
        zone={zone}
        trades={live.results}
        resetKey={symbol}
        heightClass={live.trades.length > 0 ? 'h-[26rem]' : 'h-72'}
      />
      {live.trades.length > 0 && (
        <div className="mt-3">
          <LiveTradesStrip results={live.results} tickSize={tickSize} now={live.now} />
        </div>
      )}
    </section>
  )
}
