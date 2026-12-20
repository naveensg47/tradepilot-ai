import { AssetMark } from './AssetMark'
import { useId, useState } from 'react'
import { Link } from 'react-router'
import type { Ticker } from '../api/types'
import { useChartBars } from '../hooks/useChartBars'
import { useInstruments } from '../hooks/useInstruments'
import { useSharedLivePrices } from '../hooks/useSharedLivePrices'
import { assetName } from '../lib/decisions'
import { formatAge, formatPriceToTick } from '../lib/format'
import type { Bar } from '../lib/candles'

export function MarketPulse({ now }: { now: number }) {
  const { book, loadError, connection, status } = useSharedLivePrices()
  const instruments = useInstruments()
  const [hours, setHours] = useState(6)
  return (
    <section aria-label="Market pulse" className="space-y-3">
      <div className="flex items-center justify-between gap-2">
        <h2 className="font-semibold">Market pulse</h2>
        <div role="group" aria-label="Price window" className="segments">
          {[1, 6, 24].map((h) => (
            <button key={h} type="button" aria-pressed={hours === h} onClick={() => setHours(h)}>
              {h}H
            </button>
          ))}
        </div>
      </div>
      {!Object.keys(book).length ? (
        <p className="surface p-4 text-sm text-slate-400">
          {loadError ? 'Prices unavailable' : 'Waiting for prices…'}
        </p>
      ) : (
        <div className="quote-grid grid gap-4">
          {Object.values(book).map(({ ticker }) => (
            <Quote
              key={ticker.symbol}
              ticker={ticker}
              tick={instruments[ticker.symbol]?.tickSize}
              now={now}
              hours={hours}
              offline={connection !== 'open' || status?.state !== 'CONNECTED'}
            />
          ))}
        </div>
      )}
    </section>
  )
}

function Quote({
  ticker,
  tick,
  now,
  hours,
  offline,
}: {
  ticker: Ticker
  tick?: string
  now: number
  hours: number
  offline: boolean
}) {
  const { symbol } = ticker
  const { bars, error, loading } = useChartBars(symbol, '5m', ticker, 288)
  const series = bars.slice(-hours * 12)
  const first = series[0]
  const last = series.at(-1)
  const gap = series.some((b, i) => i > 0 && b.time - series[i - 1].time !== 300)
  const history = !!last && now / 1000 - last.time >= 600
  const complete = series.length === hours * 12 && !gap && !error && last && first.open > 0
  const delta = complete && last ? 100 * (last.close / first.open - 1) : null
  const stamp = Date.parse(ticker.timestamp ?? '')
  const stale =
    ticker.stale || offline || !Number.isFinite(stamp) || now - stamp > 60000 || stamp - now > 60000
  return (
    <article className="surface quote">
      <div className="flex items-center gap-3">
        <AssetMark symbol={symbol} />
        <Link
          className="group flex min-w-0 flex-wrap items-baseline gap-x-2 font-semibold hover:text-sky-300"
          to={'/markets/' + symbol}
        >
          {assetName(symbol)} <span className="text-xs font-medium text-slate-400">{symbol}</span>
          <span className="sr-only">Open chart</span>
        </Link>
        <span className={'ml-auto text-xs ' + (stale ? 'text-amber-300' : 'text-slate-400')}>
          {stale ? 'Last quote · ' : ''}
          {formatAge(ticker.timestamp, now)}
        </span>
      </div>
      <div className="mt-3 flex flex-wrap items-center gap-3">
        <strong className="quote-number">{formatPriceToTick(ticker.lastPrice, tick)}</strong>
        {delta !== null && Number.isFinite(delta) && !history && !stale && (
          <span
            title="Change from the first five-minute bar’s open to the last available price"
            className={'change ' + (delta < 0 ? 'fall' : delta > 0 ? 'rise' : '')}
          >
            {delta > 0 ? '+' : ''}
            {delta.toFixed(2)}%
          </span>
        )}
      </div>
      {error || !last || gap || series.length < 2 ? (
        <div className="grid h-28 place-items-center text-sm text-slate-400">
          {error
            ? 'Price history unavailable'
            : gap
              ? 'Gap in candle history'
              : loading
                ? 'Loading history…'
                : 'Awaiting candles'}
        </div>
      ) : (
        <Trace
          key={hours}
          bars={series}
          symbol={symbol}
          tick={tick}
          historical={history}
          partial={!complete}
        />
      )}
    </article>
  )
}

function Trace({
  bars,
  symbol,
  tick,
  historical,
  partial,
}: {
  bars: readonly Bar[]
  symbol: string
  tick?: string
  historical: boolean
  partial: boolean
}) {
  const id = useId()
  const [cursor, setCursor] = useState<number | null>(null)
  const prices = bars.map((b) => b.close)
  const low = Math.min(...prices),
    high = Math.max(...prices)
  const last = bars[bars.length - 1]
  const color =
    last.close === bars[0].open ? '#9aa9d4' : last.close > bars[0].open ? '#41dbb0' : '#ff7895'
  const x = (i: number) => (i / (bars.length - 1)) * 600
  const y = (p: number) => (high === low ? 50 : 92 - (84 * (p - low)) / (high - low))
  const line = prices.map((p, i) => (i ? 'L' : 'M') + x(i) + ',' + y(p)).join('')
  const time = (b: Bar) =>
    new Date(b.time * 1000).toLocaleTimeString([], {
      hour: '2-digit',
      minute: '2-digit',
      hour12: false,
    })
  const i = Math.min(cursor ?? bars.length - 1, bars.length - 1)
  const readout = time(bars[i]) + ' · ' + formatPriceToTick(String(prices[i]), tick)
  return (
    <>
      <div className="trace" style={{ color }}>
        <svg
          aria-hidden="true"
          width="100%"
          height="100%"
          viewBox="0 0 600 100"
          preserveAspectRatio="none"
        >
          <defs>
            <linearGradient id={id} x1="0" y1="0" x2="0" y2="1">
              <stop stopColor={color} stopOpacity=".24" />
              <stop offset="1" stopColor={color} stopOpacity=".01" />
            </linearGradient>
          </defs>
          <path d="M0 15H600M0 50H600M0 85H600" stroke="#303744" strokeDasharray="3 5" />
          <path d={line + ' L600,100 H0Z'} fill={'url(#' + id + ')'} />
          <path
            d={line}
            stroke={color}
            fill="none"
            strokeWidth="2"
            strokeLinejoin="round"
            vectorEffect="non-scaling-stroke"
          />
          {cursor !== null && <path d={'M' + x(i) + ' 0v100'} stroke="currentColor" />}
        </svg>
        <span className="trace-dot" style={{ left: x(i) / 6 + '%', top: y(prices[i]) + '%' }} />
        <input
          type="range"
          min={0}
          max={bars.length - 1}
          value={i}
          aria-label={symbol + ' five-minute close'}
          aria-valuetext={readout}
          onChange={(e) => setCursor(Number(e.target.value))}
          onFocus={() => setCursor(i)}
          onBlur={() => setCursor(null)}
          onPointerMove={(e) => {
            const bounds = e.currentTarget.getBoundingClientRect()
            setCursor(
              Math.max(
                0,
                Math.min(
                  bars.length - 1,
                  Math.round(((e.clientX - bounds.left) / bounds.width) * (bars.length - 1)),
                ),
              ),
            )
          }}
          onPointerLeave={() => setCursor(null)}
        />
      </div>
      <div className="flex justify-between gap-1 text-xs text-slate-400">
        <span>{time(bars[0])}</span>
        <span className={historical ? 'text-amber-300' : ''}>
          {historical ? new Date(last.time * 1000).toLocaleDateString() + ' · ' : ''}
          {cursor === null ? (partial ? 'Partial · ' : '') + '5m bars' : readout}
        </span>
        <span>{time(last)}</span>
      </div>
    </>
  )
}
