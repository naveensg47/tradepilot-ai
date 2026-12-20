import { AssetMark } from './AssetMark'
import { instrumentName } from '../lib/instruments'
import {
  formatAge,
  formatCompact,
  formatDelay,
  formatPriceToTick,
  formatSpread,
} from '../lib/format'
import type { SymbolState } from '../lib/priceBook'

/** Props of {@link PriceCard}. */
interface PriceCardProps {
  state: SymbolState
  selected: boolean
  onSelect: (symbol: string) => void
  /** Current time, passed in so the "updated" age re-renders on a timer and is testable. */
  nowMillis: number
  /** Instrument tick size; prices are rounded to it. Exact digits are shown while unknown. */
  tickSize?: string
}

const directionColour = {
  up: 'text-emerald-400',
  down: 'text-rose-400',
  flat: 'text-slate-100',
} as const

/**
 * One instrument: big last price that flashes green or red on each change, then mark price, best
 * bid and ask, spread, 24h volume, how long ago it updated and the feed delay (exchange to this
 * screen). Clicking selects it for the chart.
 */
export function PriceCard({ state, selected, onSelect, nowMillis, tickSize }: PriceCardProps) {
  const price = (value: string | null) => formatPriceToTick(value, tickSize)
  const { ticker, direction, changeCount, delayMs } = state
  const name = instrumentName(ticker.symbol)
  const flash = direction === 'flat' || changeCount === 0 ? '' : `flash-${direction}`
  return (
    <button
      type="button"
      onClick={() => onSelect(ticker.symbol)}
      aria-pressed={selected}
      className={`price-tile w-full min-w-0 rounded-2xl border p-4 text-left transition-colors ${
        selected
          ? 'border-sky-500 bg-slate-900'
          : 'border-slate-800 bg-slate-900/60 hover:border-slate-600'
      }`}
    >
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div className="flex items-center gap-3">
          <AssetMark symbol={ticker.symbol} />
          <div>
            <h2 className="text-base font-semibold">{ticker.symbol}</h2>
            {name && <p className="text-xs text-slate-400">{name}</p>}
          </div>
          {ticker.stale && (
            <span className="rounded bg-amber-500/15 px-2 py-0.5 text-xs font-medium text-amber-300">
              Stale
            </span>
          )}
        </div>

        <p
          key={changeCount}
          data-testid="last-price"
          className={`quote-number rounded ${directionColour[direction]} ${flash}`}
        >
          {price(ticker.lastPrice)}
        </p>
      </div>

      <dl className="quote-stats">
        <div>
          <dt className="text-slate-400">Mark</dt>
          <dd className="text-right font-mono whitespace-nowrap tabular-nums">
            {price(ticker.markPrice)}
          </dd>
        </div>
        <div>
          <dt className="text-slate-400">Bid / Ask</dt>
          <dd className="text-right font-mono whitespace-nowrap tabular-nums">
            {price(ticker.bestBid)} / {price(ticker.bestAsk)}
          </dd>
        </div>
        <div>
          <dt className="text-slate-400">Spread</dt>
          <dd className="text-right font-mono whitespace-nowrap tabular-nums">
            {formatSpread(ticker.bestBid, ticker.bestAsk)}
          </dd>
        </div>
        <div>
          <dt className="text-slate-400">24h volume</dt>
          <dd className="text-right font-mono whitespace-nowrap tabular-nums">
            {formatCompact(ticker.volume24h)}
          </dd>
        </div>
        <div>
          <dt className="text-slate-400">Updated</dt>
          <dd className="text-right">{formatAge(ticker.timestamp, nowMillis)}</dd>
        </div>
        <div>
          <dt className="text-slate-400" title="Time from the exchange to your screen">
            Delay
          </dt>
          <dd className="text-right font-mono tabular-nums" data-testid="feed-delay">
            {formatDelay(delayMs)}
          </dd>
        </div>{' '}
      </dl>
    </button>
  )
}
