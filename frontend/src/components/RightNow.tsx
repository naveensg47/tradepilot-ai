import { useQuery } from '@tanstack/react-query'
import type { ReactNode } from 'react'
import { Link } from 'react-router'
import { fetchCalendarEvents } from '../api/autopilotApi'
import type { AutopilotStatus, Trade } from '../api/autopilotTypes'
import type { ReadyTrade } from '../api/insightsTypes'
import { fetchTradingMoods, MOOD_KEY } from '../api/moodApi'
import { useMarketHours } from '../hooks/useMarketHours'
import { assetName } from '../lib/decisions'
import { formatPriceToTick } from '../lib/format'
import { formatSignedUsd, moneyTone, type LivePnl } from '../lib/money'
import { currentMoodText } from '../lib/moods'
import type { PlanObservation } from '../lib/planObservation'
import { headline, nextNews, soonText, type NowTone } from '../lib/rightNow'
import { signedPoints } from '../lib/scorecard'
import { OPENS_CLASS, useOpenOnClick } from '../hooks/useOpenOnClick'
import { finalTarget, tradePath } from '../lib/trades'
import { SideBadge } from './SideBadge'
import { StrategyLine } from './StrategyLine'
import { TradeLadder } from './TradeLadder'

/** Running trades written out in the panel; the rest are one link away. */
const TRADES_SHOWN = 3

/** Background and dot of the headline, by tone. Closed markets are quiet, not a warning. */
const TONES: Readonly<Record<NowTone, { panel: string; dot: string }>> = {
  ok: { panel: 'bg-emerald-500/10', dot: 'bg-emerald-400' },
  wait: { panel: 'bg-amber-500/10', dot: 'bg-amber-400' },
  stop: { panel: 'bg-rose-500/10', dot: 'bg-rose-400' },
  closed: { panel: 'bg-slate-800/40', dot: 'bg-slate-400' },
}

/** Something that needs a look: what, why, and the page to look at. */
export interface Alert {
  title: string
  text: string
  to: string
}

/** A running trade with what the live price makes of it. */
export interface RunningTrade {
  trade: Trade
  pnl: LivePnl | null
  /** The price when it is new enough to place on the trade's line, else null. */
  fresh: number | null
  tickSize?: string
}

/** A waiting trade idea with how far its price is. */
export interface WaitingPlan {
  trade: ReadyTrade
  watch: PlanObservation
}

/**
 * Home's first panel (ADR-0162): one answer to "what is it doing?", then what is running now, what
 * comes next and what needs a look. It replaces the market-closed note, the warnings, the open
 * trades card and the autopilot card, which each told a part of it.
 */
export function RightNow({
  status,
  loading,
  trades,
  tradesLoading = false,
  together,
  pending,
  plans,
  alerts,
  now,
}: {
  /** The status, or null when it is missing or too old to trust. */
  status: AutopilotStatus | null
  /** True until the status was read for the first time. */
  loading: boolean
  /** Running trades, or null when the list is missing or too old to trust. */
  trades: RunningTrade[] | null
  /** True until the trades were read for the first time: not a problem yet. */
  tradesLoading?: boolean
  /** What several running trades make together at live prices; null with one or none. */
  together: { usd: number | null; unpriced: number } | null
  /** True while an order has no answer yet. */
  pending: boolean
  /** Waiting ideas, or null when they are missing or too old to trust. */
  plans: WaitingPlan[] | null
  alerts: Alert[]
  now: number
}) {
  const hours = useMarketHours()
  const open = trades?.filter((t) => t.trade.status === 'OPEN').length ?? 0
  const count = trades && { open, waiting: trades.length - open }
  const checking = loading || hours.loading
  const answer = checking
    ? { title: 'Checking the autopilot…', text: '', tone: 'closed' as const }
    : headline(status, hours, count, now)
  const tone = TONES[answer.tone]
  const more = (trades?.length ?? 0) - TRADES_SHOWN
  return (
    <section aria-label="Right now" className="surface overflow-hidden">
      <div
        className={`flex flex-wrap items-start justify-between gap-x-6 gap-y-2 px-5 py-4 ${tone.panel}`}
      >
        <div className="flex min-w-0 items-start gap-3" role="status" aria-label="State">
          <span aria-hidden className={`mt-2 size-3 shrink-0 rounded-full ${tone.dot}`} />
          <div className="min-w-0">
            <p className="text-xl font-semibold tracking-tight text-slate-100">{answer.title}</p>
            <p className="mt-0.5 text-sm text-slate-300">{answer.text}</p>
          </div>
        </div>
        <MoodLine />
      </div>
      <div className="grid divide-y divide-slate-800 border-t border-slate-800 lg:grid-cols-3 lg:divide-x lg:divide-y-0">
        <Cell label="Now">
          {together && together.usd !== null && (
            <p className="mb-3 text-xs text-slate-400">
              Together{' '}
              <span className={`text-sm font-semibold tabular-nums ${moneyTone(together.usd)}`}>
                {formatSignedUsd(together.usd)}
              </span>{' '}
              before fees
              {together.unpriced > 0 && `; ${together.unpriced} without a live price left out`}
            </p>
          )}
          {trades === null ? (
            <p className="text-sm text-slate-400">
              {tradesLoading ? 'Checking…' : 'Open trades not confirmed.'}
            </p>
          ) : trades.length === 0 ? (
            <p className="text-sm text-slate-300">
              {pending ? 'An order is waiting for Delta’s answer.' : 'No open trades.'}
            </p>
          ) : (
            <ul className="space-y-4">
              {trades.slice(0, TRADES_SHOWN).map((t) => (
                <TradeRow key={t.trade.id} {...t} />
              ))}
            </ul>
          )}
          {more > 0 && (
            <Link to="/positions" className="mt-3 block text-sm text-sky-300 hover:underline">
              {more} more running →
            </Link>
          )}
        </Cell>
        <Cell label="Next">
          <Next plans={plans} closedUntil={hours.allClosed ? hours.reopensAt : null} now={now} />
        </Cell>
        <Cell label="Needs a look">
          {alerts.length === 0 ? (
            <p className="text-sm text-slate-300">
              {checking || !status || trades === null ? 'Checking…' : 'Nothing right now.'}
            </p>
          ) : (
            <ul className="space-y-3">
              {alerts.map((a) => (
                <li key={a.title}>
                  <Link to={a.to} className="group block">
                    <span className="text-sm font-medium text-amber-200 group-hover:underline">
                      {a.title} →
                    </span>
                    <span className="mt-0.5 block text-xs text-slate-400">{a.text}</span>
                  </Link>
                </li>
              ))}
            </ul>
          )}
        </Cell>
      </div>
    </section>
  )
}

/** One of the three columns under the headline. */
function Cell({ label, children }: { label: string; children: ReactNode }) {
  return (
    <section aria-label={label} className="min-w-0 px-5 py-4">
      <h2 className="mb-2 text-xs font-medium text-slate-400">{label}</h2>
      {children}
    </section>
  )
}

/** What happens next: the reopening, the nearest waiting idea and the next big news. */
function Next({
  plans,
  closedUntil,
  now,
}: {
  plans: WaitingPlan[] | null
  closedUntil: string | null
  now: number
}) {
  const events = useQuery({
    queryKey: ['calendar', 'events', 2],
    queryFn: () => fetchCalendarEvents(2),
    refetchInterval: 10 * 60_000,
  })
  const news = nextNews(events.data ?? [], now)
  const nearest = [...(plans ?? [])].sort(
    (a, b) => (a.watch.distancePct ?? Infinity) - (b.watch.distancePct ?? Infinity),
  )[0]
  return (
    <div className="space-y-2 text-sm text-slate-300">
      {closedUntil && <p>Markets open {soonText(closedUntil, now)}.</p>}
      {nearest ? (
        <Link to={`/markets/${nearest.trade.symbol}`} className="group block">
          <span className="flex items-center gap-2">
            <SideBadge sell={nearest.trade.direction === 'SHORT'} />
            <span className="font-medium text-slate-100 group-hover:underline">
              {assetName(nearest.trade.symbol)} at{' '}
              {Number(nearest.trade.triggerPrice).toLocaleString('en-US')}
            </span>
          </span>
          <span className="mt-1 block text-xs text-slate-400">
            A waiting idea{plans && plans.length > 1 ? `, and ${plans.length - 1} more` : ''}.{' '}
            {nearest.trade.reason}
          </span>
        </Link>
      ) : plans === null ? (
        <p className="text-slate-400">Waiting ideas not confirmed.</p>
      ) : (
        !closedUntil && <p>No trade planned yet.</p>
      )}
      {!closedUntil && news && (
        <Link to="/autopilot/news" className="block text-xs text-slate-400 hover:underline">
          No new trades around {news}. What it did before →
        </Link>
      )}
    </div>
  )
}

/** A running trade: side, market, result now, the prices, its strategy and its line. */
function TradeRow({ trade: t, pnl, fresh, tickSize }: RunningTrade) {
  const fmt = (v: string | number | null) =>
    formatPriceToTick(v == null ? null : String(v), tickSize)
  const waiting = t.status !== 'OPEN'
  const openOnClick = useOpenOnClick()
  return (
    <li
      className={`-mx-2 rounded px-2 py-1 text-sm ${OPENS_CLASS}`}
      {...openOnClick(tradePath(t.id))}
    >
      <div className="flex flex-wrap items-center gap-x-2 gap-y-1">
        <SideBadge sell={t.direction === 'SHORT'} />
        <Link to={tradePath(t.id)} className="font-medium hover:underline">
          {assetName(t.symbol)}
        </Link>
        <span className="ml-auto text-right">
          {pnl ? (
            <span className={`font-semibold tabular-nums ${moneyTone(pnl.usd ?? pnl.points)}`}>
              {pnl.usd != null ? formatSignedUsd(pnl.usd) : ''}{' '}
              <span className="text-xs font-medium">({signedPoints(pnl.points)})</span>
            </span>
          ) : (
            <span className="text-xs text-slate-400">
              {waiting ? 'Waiting for entry' : 'No live price'}
            </span>
          )}
        </span>
      </div>
      <div className="mt-2">
        <TradeLadder trade={t} last={waiting ? null : fresh} />
      </div>
      <p className="mt-1 text-xs text-slate-400 tabular-nums">
        Entry {fmt(t.entryPrice ?? t.plannedEntry)} · Stop {fmt(t.plan?.stopNow ?? t.stopPrice)} ·
        Target {fmt(finalTarget(t))}
      </p>
      <StrategyLine strategy={t.strategy} small className="mt-1" />
    </li>
  )
}

/** The trading mood in one line (ADR-0132), with the way to change it. Hidden until it is known. */
function MoodLine() {
  const moods = useQuery({ queryKey: MOOD_KEY, queryFn: fetchTradingMoods })
  if (!moods.data) {
    return null
  }
  return (
    <p className="pl-6 text-xs text-slate-400 sm:pt-1.5 sm:pl-0">
      Trading mood: <span className="text-slate-200">{currentMoodText(moods.data)}</span>{' '}
      <Link to="/settings/discipline" className="ml-1 text-sky-300 hover:underline">
        Change
      </Link>
    </p>
  )
}
