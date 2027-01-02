import { useQuery } from '@tanstack/react-query'
import { Link } from 'react-router'
import type { Trade } from '../api/autopilotTypes'
import { fetchForming, type FormingTrade } from '../api/formingApi'
import type { Venue } from '../api/venueApi'
import { assetName } from '../lib/decisions'
import { formatNumber, formatPriceToTick, formatTimeLeft } from '../lib/format'
import { SideBadge } from './SideBadge'

/** Trades shown at most; the nearest matter. */
const MOST = 4

/** What the card needs from Home, which loads it already. */
interface FormingCardProps {
  /** The time now. */
  now: number
  /** The Delta account in use; undefined when it could not be read. */
  venue: Venue | undefined
  /** Trades that are running or wait for their entry; null while they are not known for sure. */
  active: readonly Trade[] | null
  /** The price now of a market, or null. */
  priceOf: (symbol: string) => number | null
  /** The tick size of a market. */
  tickOf: (symbol: string) => string | undefined
}

/**
 * "Trades forming now" on Home (ADR-0210): which strategy is close to a trade, the price that
 * starts it, where it gives up and how far it aims, the nearest first.
 */
export function FormingCard({ now, venue, active, priceOf, tickOf }: FormingCardProps) {
  const forming = useQuery({
    queryKey: ['autopilot', 'forming'],
    queryFn: fetchForming,
    refetchInterval: 30_000,
  })
  const trades = forming.data?.trades.slice(0, MOST) ?? []
  return (
    <section aria-label="Trades forming now" className="surface home-panel p-4">
      <div className="flex items-center justify-between gap-2">
        <h2 className="card-title">Trades forming now</h2>
        <Link to="/strategies" className="text-sky-300 hover:underline">
          All strategies →
        </Link>
      </div>
      {venue === 'LIVE' && (
        <p className="mb-2 text-sm text-slate-400">
          These strategies trade on the testnet only, so nothing starts on your real account.
        </p>
      )}
      {forming.isPending && <p className="text-sm text-slate-400">Loading…</p>}
      {forming.isError && !forming.data && (
        <p className="text-sm text-rose-300">Could not load the forming trades.</p>
      )}
      {forming.data && trades.length === 0 && (
        <p className="text-sm text-slate-400">
          {forming.data.watched === 0
            ? 'Nothing is being watched: trading is paused or live prices are missing.'
            : `${forming.data.watched} strategies are watching. None is near a trade.`}
        </p>
      )}
      <ul className="divide-y divide-slate-800/80 text-sm">
        {trades.map((t) => (
          <FormingRow
            key={`${t.symbol} ${t.name} ${t.style}`}
            trade={t}
            running={active?.some((a) => a.symbol === t.symbol) ?? false}
            price={priceOf(t.symbol) ?? t.priceNow}
            tick={tickOf(t.symbol)}
            now={now}
          />
        ))}
      </ul>
      {trades.length > 0 && (
        <p className="mt-3 text-xs text-slate-500">
          The price must still be there when the candle closes, and the safety checks can still say
          no.
        </p>
      )}
    </section>
  )
}

/** One forming trade: what starts it, then its stop and target in price and points. */
function FormingRow({
  trade: t,
  running,
  price,
  tick,
  now,
}: {
  trade: FormingTrade
  running: boolean
  price: number
  tick: string | undefined
  now: number
}) {
  const sell = t.direction === 'SHORT'
  const at = (value: number) => formatPriceToTick(String(value), tick)
  const points = (value: number) => {
    const distance = Math.abs(value - t.start)
    return formatNumber(distance, distance >= 100 ? 0 : 1)
  }
  const away = ((sell ? price - t.start : t.start - price) / price) * 100
  return (
    <li className="space-y-1 py-2">
      <div className="flex flex-wrap items-center gap-x-3 gap-y-1">
        <SideBadge sell={sell} />
        <Link to={`/markets/${t.symbol}`} className="font-medium hover:underline">
          {assetName(t.symbol)}
        </Link>
        <span className="text-slate-300">
          {t.name}
          {t.rule && <span className="text-xs text-slate-400"> {t.rule}</span>}
        </span>
        {t.practice && (
          <span className="rounded-full bg-slate-800 px-2 py-0.5 text-xs text-slate-300">
            Practice, no order
          </span>
        )}
        <span className="text-slate-300 tabular-nums sm:ml-auto">
          {away > 0 ? `${away.toFixed(1)}% away` : 'Price is there now'}
        </span>
      </div>
      <p className="text-slate-300 tabular-nums">
        {sell ? 'Sells' : 'Buys'} if the {t.timeframe} candle closes {sell ? 'below' : 'above'}{' '}
        {at(t.start)} ({formatTimeLeft(t.closesAt, now)}).
      </p>
      <p className="text-slate-400 tabular-nums">
        Could go to <span className="text-emerald-300">{at(t.target)}</span>, {points(t.target)}{' '}
        points. Stop <span className="text-rose-300">{at(t.stop)}</span>, {points(t.stop)} points.
      </p>
      {running && (
        <p className="text-xs text-amber-200">
          A {assetName(t.symbol)} trade is already running or waiting, so this one may be skipped.
        </p>
      )}
    </li>
  )
}
