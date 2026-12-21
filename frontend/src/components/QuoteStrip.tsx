import type { CandleSource, ChartTimeframe, Ticker } from '../api/types'
import { formatAge, formatPriceToTick } from '../lib/format'
import { isForming, type Bar } from '../lib/candles'

/** A quote older than this is shown as old rather than live. */
const QUOTE_FRESH_MS = 15_000

/** Props of {@link QuoteStrip}. */
interface QuoteStripProps {
  ticker: Ticker | undefined
  /** The live price connection and the backend feed are both up. */
  feedUp: boolean
  tickSize: string | undefined
  bars: readonly Bar[]
  timeframe: ChartTimeframe
  /** Where chart candles come from; undefined when the server does not say. */
  candleSource: CandleSource | undefined
  /** Current time, milliseconds. */
  now: number
}

/**
 * The numbers under the chart's timeframe buttons (R18, U03): best bid, best ask, mark price,
 * spread, how old the quote is, where the quote and the candles come from, and whether the last
 * candle is still forming. Every value that is not known says so ("—" or "not sent"); nothing is
 * guessed, and a stale quote is called out in words, not only in colour.
 */
export function QuoteStrip({
  ticker,
  feedUp,
  tickSize,
  bars,
  timeframe,
  candleSource,
  now,
}: QuoteStripProps) {
  const price = (v: string | null | undefined) => (v == null ? '—' : formatPriceToTick(v, tickSize))
  const bid = ticker?.bestBid ?? null
  const ask = ticker?.bestAsk ?? null
  const spread = bid != null && ask != null ? Number(ask) - Number(bid) : Number.NaN
  const quoteTime = Date.parse(ticker?.timestamp ?? '')
  const fresh =
    feedUp &&
    ticker != null &&
    !ticker.stale &&
    Number.isFinite(quoteTime) &&
    now - quoteTime <= QUOTE_FRESH_MS &&
    quoteTime <= now + 1000
  const last = bars.at(-1)
  const forming = last != null && isForming(last, timeframe, Math.floor(now / 1000))

  return (
    <div
      aria-label="Quote"
      className="flex flex-wrap items-center gap-x-4 gap-y-1 border-b border-slate-800 px-3 py-2 text-xs text-slate-400 tabular-nums"
    >
      <span>
        Buyers pay (ask) <b className="text-slate-200">{price(ask)}</b>
      </span>
      <span>
        Sellers get (bid) <b className="text-slate-200">{price(bid)}</b>
      </span>
      <span title="The gap between what buyers pay and sellers get; a trade starts this far behind.">
        Spread{' '}
        <b className="text-slate-200">
          {Number.isFinite(spread) ? formatPriceToTick(String(spread), tickSize) : 'not sent'}
        </b>
      </span>
      <span title="The exchange's fair price, used for stops and liquidation.">
        Mark <b className="text-slate-200">{price(ticker?.markPrice)}</b>
      </span>
      <span data-testid="quote-age" className={fresh ? undefined : 'text-amber-300'}>
        {ticker == null
          ? 'No live quote yet'
          : fresh
            ? `Quote ${formatAge(ticker.timestamp, now)}`
            : `Quote is old (${formatAge(ticker.timestamp, now)}) · check the feed`}
      </span>
      <span>
        Quote from your Delta account's live feed
        {candleSource ? ` · Candles from ${candleSource.label}` : ''}
      </span>
      {forming && (
        <span data-testid="forming-note">
          Last candle still forming: it can change until it closes.
        </span>
      )}
    </div>
  )
}
