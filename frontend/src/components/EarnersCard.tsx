import { useQuery } from '@tanstack/react-query'
import type { ReactNode } from 'react'
import { Link } from 'react-router'
import { fetchCalendarEvents } from '../api/autopilotApi'
import type { Trade } from '../api/autopilotTypes'
import { fetchMultiDay } from '../api/multiDayApi'
import type { MultiDayMarket } from '../api/multiDayTypes'
import { fetchNewsMove, NEWS_MOVE_KEY } from '../api/newsMoveApi'
import { fetchStrategyRecords } from '../api/researchApi'
import type { StrategyRecord } from '../api/researchTypes'
import type { Venue } from '../api/venueApi'
import { assetName } from '../lib/decisions'
import {
  nextStart,
  nextTradedNews,
  NEWS_RULE,
  ruleRecord,
  topEarners,
  TREND_RULE,
  type Earner,
} from '../lib/earners'
import { formatPriceToTick, formatWhen } from '../lib/format'
import { formatSignedUsd, moneyTone } from '../lib/money'
import { MULTI_DAY_KEY, RECORDS_KEY } from '../lib/strategyKeys'

/** Other strategies shown under the two rules. */
const MOST_OTHERS = 3

/** What the card needs from Home, which loads it already. */
interface EarnersCardProps {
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
 * "What earns" on Home (ADR-0208): first the two rules that made money in long tests, each with
 * what it waits for now and what its own trades really made, then the other strategies that are up.
 */
export function EarnersCard({ now, venue, active, priceOf, tickOf }: EarnersCardProps) {
  const records = useQuery({
    queryKey: [...RECORDS_KEY, venue],
    queryFn: () => fetchStrategyRecords(venue),
    refetchInterval: 60_000,
  })
  const trend = useQuery({
    queryKey: MULTI_DAY_KEY,
    queryFn: fetchMultiDay,
    refetchInterval: 60_000,
  })
  const news = useQuery({
    queryKey: NEWS_MOVE_KEY,
    queryFn: fetchNewsMove,
    refetchInterval: 60_000,
  })
  const events = useQuery({
    queryKey: ['calendar', 'events', 14],
    queryFn: () => fetchCalendarEvents(14),
    refetchInterval: 10 * 60_000,
  })
  const others = topEarners(records.data ?? [], MOST_OTHERS)
  const release = nextTradedNews(events.data ?? [], now)
  const live = venue === 'LIVE'
  return (
    <section aria-label="What earns" className="surface home-panel p-4">
      <div className="flex items-center justify-between gap-2">
        <h2 className="card-title">What earns</h2>
        <Link to="/strategies" className="text-sky-300 hover:underline">
          All strategies →
        </Link>
      </div>
      {live && (
        <p className="mb-2 text-sm text-slate-400">
          These two rules trade on the testnet only. The results below are of your real account.
        </p>
      )}
      <ul className="divide-y divide-slate-800/80 text-sm">
        <Rule
          name="5-day trend trades"
          to="/positions"
          past="On 9 years of past prices: 43 of 100 won, a win pays twice a loss. About +20% of the risk per trade after costs."
          records={records.data}
          rule={TREND_RULE}
        >
          {trend.isError && !trend.data
            ? 'Could not load what it waits for.'
            : trend.data && !trend.data.enabled
              ? 'Switched off.'
              : !live &&
                trend.data?.markets.map((m) => (
                  <TrendMarket
                    key={m.symbol}
                    market={m}
                    running={runningTrend(active, m.symbol)}
                    price={priceOf(m.symbol)}
                    tick={tickOf(m.symbol)}
                  />
                ))}
        </Rule>
        <Rule
          name="Gold right after big news"
          to="/autopilot/news"
          past="On past news since 2022: 36 of 53 won, about +0.2% of the price per trade after costs."
          records={records.data}
          rule={NEWS_RULE}
        >
          {news.isError && !news.data
            ? 'Could not load its switch.'
            : news.data && !news.data.enabled
              ? 'Switched off.'
              : !live &&
                news.data &&
                (release
                  ? `Next: ${release.label}, ${formatWhen(release.at, now)}.`
                  : events.isSuccess && 'No Fed, inflation or jobs news in the next two weeks.')}
        </Rule>
      </ul>
      {others.length > 0 && (
        <>
          <h3 className="mt-3 text-xs text-slate-400">Also up after fees so far</h3>
          <ul className="divide-y divide-slate-800/80 text-sm">
            {others.map((e) => (
              <OtherRow key={`${e.source}${e.name}${e.symbol}`} earner={e} />
            ))}
          </ul>
        </>
      )}
      {records.isError && !records.data && (
        <p className="mt-2 text-sm text-rose-300">Could not load the results so far.</p>
      )}
      <p className="mt-3 text-xs text-slate-500">
        Past tests are no promise, and a few trades can be luck.
      </p>
    </section>
  )
}

/** The running or waiting trend trade of a market; undefined when there is none. */
function runningTrend(active: readonly Trade[] | null, symbol: string): Trade | undefined {
  return active?.find((t) => t.symbol === symbol && t.strategy?.name === TREND_RULE)
}

/** One rule: its past test, what it does now and what its own trades made. */
function Rule({
  name,
  to,
  past,
  records,
  rule,
  children,
}: {
  name: string
  to: string
  past: string
  records: readonly StrategyRecord[] | undefined
  rule: string
  children: ReactNode
}) {
  const record = records && ruleRecord(records, rule)
  return (
    <li className="flex flex-col gap-x-6 gap-y-1 py-2 sm:flex-row sm:items-baseline">
      <div className="min-w-0 sm:flex-1">
        <Link to={to} className="font-medium text-slate-100 hover:underline">
          {name}
        </Link>
        <div className="text-slate-300 tabular-nums">{children}</div>
        <p className="text-xs text-slate-400">{past}</p>
      </div>
      {record && (
        <Made
          trades={record.trades}
          wins={record.wins}
          pnl={record.pnl}
          none="No closed trades yet"
        />
      )}
    </li>
  )
}

/** What the trend rule does on one market: its running trade, or the nearer start price. */
function TrendMarket({
  market,
  running,
  price,
  tick,
}: {
  market: MultiDayMarket
  running: Trade | undefined
  price: number | null
  tick: string | undefined
}) {
  const name = assetName(market.symbol)
  if (running) {
    const side = running.direction === 'SHORT' ? 'sell' : 'buy'
    return (
      <p>
        {name}: a {side} is {running.status === 'OPEN' ? 'running' : 'waiting for its price'} now.
      </p>
    )
  }
  const next = nextStart(market, price)
  return (
    <p>
      {name}:{' '}
      {next
        ? `${next.buy ? 'buys above' : 'sells below'} ${formatPriceToTick(String(next.price), tick)}, ${next.awayPct.toFixed(1)}% away`
        : 'waiting for prices'}
    </p>
  )
}

/** Another strategy that is up. */
function OtherRow({ earner: e }: { earner: Earner }) {
  return (
    <li className="flex items-baseline justify-between gap-4 py-2">
      <span className="min-w-0 font-medium text-slate-100">
        {e.name} <span className="text-xs font-normal text-slate-400">{assetName(e.symbol)}</span>
      </span>
      <Made trades={e.trades} wins={e.wins} pnl={e.pnl} />
    </li>
  )
}

/** Money made and trades won, or a word when there are none. */
function Made({
  trades,
  wins,
  pnl,
  none,
}: {
  trades: number
  wins: number
  pnl: number
  none?: string
}) {
  if (trades === 0) return <p className="text-xs text-slate-400">{none}</p>
  return (
    <p className="shrink-0 whitespace-nowrap tabular-nums sm:text-right">
      <span className={`font-semibold ${moneyTone(pnl)}`}>{formatSignedUsd(pnl)}</span>{' '}
      <span className="text-xs text-slate-400">
        {wins} of {trades} won
      </span>
    </p>
  )
}
