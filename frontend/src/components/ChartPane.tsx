import { useChartBars } from '../hooks/useChartBars'
import { useChartOverlays, type ChartLayers } from '../hooks/useChartOverlays'
import { useInstruments } from '../hooks/useInstruments'
import { useNow } from '../hooks/useNow'
import { useSharedLivePrices } from '../hooks/useSharedLivePrices'
import type { ChartTimeframe } from '../api/types'
import type { ChartSync } from '../lib/chartSync'
import { formatAge, formatPriceToTick } from '../lib/format'
import { instrumentName } from '../lib/instruments'
import { AiPlanLegend } from './AiPlanLegend'
import { AssetMark } from './AssetMark'
import { BigPictureBadge } from './BigPictureBadge'
import { CandleChart } from './CandleChart'
import { LiveTradesStrip } from './LiveTradesStrip'
import { RegimeBadge } from './RegimeBadge'
import { DeskLink } from './Workspace'

/** A price older than this is shown as old rather than live, as in the quote strip. */
const QUOTE_FRESH_MS = 15_000
/** Candles loaded, as on the instrument page, so both share one request. */
const CHART_CANDLES = 500

/** Props of {@link ChartPane}. */
interface ChartPaneProps {
  symbol: string
  timeframe: ChartTimeframe
  layers: ChartLayers
  /** The group of charts that move together. */
  sync: ChartSync
}

/**
 * One instrument of the side-by-side page (ADR-0126): name and live price, the candle chart with the
 * open trade and the AI's plan on it, and the plan in words. Open trades are listed under the chart
 * and not above it, so the charts stay level with each other when only one market has a trade.
 */
export function ChartPane({ symbol, timeframe, layers, sync }: ChartPaneProps) {
  const live = useSharedLivePrices()
  const now = useNow()
  const tickSize = useInstruments()[symbol]?.tickSize
  const ticker = live.book[symbol]?.ticker
  const { bars, loading, error } = useChartBars(symbol, timeframe, ticker, CHART_CANDLES)
  const price = bars.at(-1)?.close
  const overlays = useChartOverlays(symbol, timeframe, layers, price, tickSize)
  const quoteAge = now - Date.parse(ticker?.timestamp ?? '')
  const fresh =
    live.connection === 'open' &&
    live.status?.state === 'CONNECTED' &&
    ticker?.stale === false &&
    quoteAge >= -1000 &&
    quoteAge <= QUOTE_FRESH_MS
  const name = instrumentName(symbol) ?? symbol
  const shownPrice = ticker?.lastPrice ?? (price === undefined ? undefined : String(price))

  return (
    <section aria-label={name} className="min-w-0 overflow-hidden surface">
      <header className="flex flex-wrap items-center justify-between gap-3 border-b border-slate-800 px-3 py-2.5">
        <div className="flex items-center gap-3">
          <AssetMark symbol={symbol} />
          <div>
            <h2 className="font-semibold">{name}</h2>
            <p className="text-xs text-slate-400">{symbol}</p>
          </div>
        </div>
        <div className="text-right">
          <span className="quote-number">{formatPriceToTick(shownPrice, tickSize)}</span>
          <QuoteAge
            hasQuote={ticker != null}
            fresh={fresh}
            age={formatAge(ticker?.timestamp ?? null, now)}
          />
        </div>
      </header>
      <div className="flex min-h-11 flex-wrap items-center justify-between gap-2 px-3 pt-2">
        <div className="flex flex-wrap items-center gap-2">
          {overlays.latest && <RegimeBadge regime={overlays.latest.regime} />}
          <BigPictureBadge
            trend={overlays.latest?.bigPicture}
            detail={overlays.latest?.bigPictureDetail}
          />
        </div>
        <DeskLink to={`/markets/${symbol}`}>Full chart</DeskLink>
      </div>
      {error && (
        <p role="alert" className="px-3 pt-2 text-sm text-rose-300">
          Could not load candles: {error.message}
        </p>
      )}
      {loading && <p className="px-3 pt-2 text-sm text-slate-400">Loading candles…</p>}
      <div className="p-2">
        <CandleChart
          bars={bars}
          tickSize={tickSize}
          markers={overlays.markers}
          levels={overlays.levels}
          zone={overlays.zone}
          plan={overlays.plan}
          trades={overlays.live.results}
          resetKey={`${symbol}:${timeframe}`}
          heightClass="h-[clamp(20rem,54vh,40rem)]"
          sync={sync}
        />
      </div>
      {overlays.live.unavailable && (
        <p role="alert" className="px-3 pb-2 text-sm text-amber-300">
          Position update unavailable · trade lines hidden. Verify on Delta.
        </p>
      )}
      {overlays.live.trades.length > 0 && (
        <div className="px-3 pb-3">
          <LiveTradesStrip results={overlays.live.results} tickSize={tickSize} now={now} />
        </div>
      )}
      {layers.plan && (
        <AiPlanLegend
          calls={overlays.calls}
          record={overlays.record}
          trade={overlays.upNext}
          moreTrades={overlays.waiting.length - 1}
          price={price}
          tickSize={tickSize}
          unavailable={overlays.planUnavailable}
          loading={overlays.planLoading}
        />
      )}
    </section>
  )
}

/** How old the price is; an old one is called out in words, not only in colour. */
function QuoteAge({ hasQuote, fresh, age }: { hasQuote: boolean; fresh: boolean; age: string }) {
  if (!hasQuote) {
    return <p className="text-xs text-slate-400">Candle close, no live price yet</p>
  }
  return (
    <p className={`text-xs ${fresh ? 'text-slate-400' : 'text-amber-300'}`}>
      {fresh ? `Live · ${age}` : `Old price (${age}) · check the feed`}
    </p>
  )
}
