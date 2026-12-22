import { Link } from 'react-router'
import { useChartBars } from '../hooks/useChartBars'
import { useInstruments } from '../hooks/useInstruments'
import { useSharedLivePrices } from '../hooks/useSharedLivePrices'
import { assetName } from '../lib/decisions'
import { formatPriceToTick } from '../lib/format'
import { dayChangePct } from '../lib/dayChange'
import type { SymbolState } from '../lib/priceBook'

/**
 * Live prices in the top bar (ADR-0123), so every page shows where the markets are. Each one opens
 * its chart. Hidden on narrow screens, where Home and Markets show the same prices.
 */
export function MarketTicker() {
  const { book } = useSharedLivePrices()
  const instruments = useInstruments()
  return (
    <nav aria-label="Live prices" className="market-ticker">
      {Object.values(book).map((state) => (
        <TickerItem
          key={state.ticker.symbol}
          state={state}
          tickSize={instruments[state.ticker.symbol]?.tickSize}
        />
      ))}
    </nav>
  )
}

/** One market: name, live price and the change over the last 24 hours once candles have loaded. */
function TickerItem({ state, tickSize }: { state: SymbolState; tickSize?: string }) {
  const { ticker } = state
  const { connection, status } = useSharedLivePrices()
  const { bars } = useChartBars(ticker.symbol, '1h', ticker, 25)
  const old = ticker.stale || connection !== 'open' || status?.state !== 'CONNECTED'
  const change = old ? null : dayChangePct(bars)
  return (
    <Link
      to={`/markets/${ticker.symbol}`}
      title={old ? 'Last known price; the live feed is not confirmed' : 'Change over 24 hours'}
    >
      <span className="text-slate-400">{assetName(ticker.symbol)}</span>
      <b className={old ? 'text-amber-300' : 'text-slate-100'}>
        {formatPriceToTick(ticker.lastPrice, tickSize)}
      </b>
      {change !== null && (
        <span className={change < 0 ? 'fall' : 'rise'}>
          {change < 0 ? '−' : '+'}
          {Math.abs(change).toFixed(2)}%
        </span>
      )}
    </Link>
  )
}
