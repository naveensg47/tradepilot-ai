import { WorkspaceTitle } from '../components/Workspace'
import { observePlan } from '../lib/planObservation'
import { useQuery } from '@tanstack/react-query'
import type { ReactNode } from 'react'
import { Link } from 'react-router'
import { fetchDisciplineSettings, fetchExchangeAccount, fetchTrades } from '../api/autopilotApi'
import type { Trade } from '../api/autopilotTypes'
import { fetchReadyTrades } from '../api/insightsApi'
import { fetchSizeByResults } from '../api/sizeByResultsApi'
import { fetchVenue, VENUE_KEY } from '../api/venueApi'
import { MarketPulse } from '../components/MarketPulse'
import { PracticeCard } from '../components/pastday/PracticeCard'
import { EarnersCard } from '../components/EarnersCard'
import { FormingCard } from '../components/FormingCard'
import { GamePlanCard } from '../components/GamePlanCard'
import { NewsNowCard } from '../components/NewsNowCard'
import { RightNow, type Alert } from '../components/RightNow'
import { RunningTestsCard } from '../components/RunningTestsCard'
import { RealMoneyBadge } from '../components/RealMoneyBadge'
import { SideBadge } from '../components/SideBadge'
import { useAutopilotStatus } from '../hooks/useAutopilotStatus'
import { useInstruments } from '../hooks/useInstruments'
import { useMarketHours } from '../hooks/useMarketHours'
import { OPENS_CLASS, useOpenOnClick } from '../hooks/useOpenOnClick'
import { useNow } from '../hooks/useNow'
import { useSharedLivePrices } from '../hooks/useSharedLivePrices'
import { OpportunityQueue } from '../components/OpportunityQueue'
import { assetName, formatUsd } from '../lib/decisions'
import { looseLimits, looseLimitsTitle } from '../lib/discipline'
import { formatAge } from '../lib/format'
import {
  closedSummary,
  formatSignedUsd,
  livePnl,
  moneyTone,
  wonCount,
  wonShare,
} from '../lib/money'
import { dayOf, filterRange } from '../lib/dateFilter'
import { balanceView, openResult } from '../lib/home'
import { smallerGroups } from '../lib/sizeByResults'
import { statusAlerts } from '../lib/rightNow'
import { positionQuote } from '../lib/positionQuote'
import { EXIT_REASON_LABELS, tradePath } from '../lib/trades'

/** Statuses that count as "on now": waiting for the entry, or open. */
const ACTIVE: ReadonlySet<Trade['status']> = new Set(['WAITING_FOR_ENTRY', 'OPEN'])
/** Closed trades shown at the bottom. */
const RECENT_CLOSED = 5
/** Markets whose closed hours matter here; bitcoin never closes. */
const DELTA_MARKETS = ['XAUTUSD'] as const
/** The most trades the backend sends at once. */
const MOST_TRADES = 200

/**
 * Home (/, ADR-0042, ADR-0123, ADR-0162): "what is it doing, and how am I doing?" on one screen.
 * The "Right now" panel answers the first: the true state, what is running, what comes next and
 * what needs a look. Then four big numbers, live prices, the AI's waiting trades when there are
 * any, the last trades, today's plan and the tests that are running (ADR-0194). Every block links
 * to the page with the full detail.
 */
export function HomePage() {
  const now = useNow(1_000)
  const live = useSharedLivePrices()
  const { book } = live
  const instruments = useInstruments()
  const openOnClick = useOpenOnClick()
  const hours = useMarketHours()
  const status = useAutopilotStatus()
  const trades = useQuery({
    queryKey: ['autopilot', 'trades', 'home'],
    queryFn: () => fetchTrades(50),
    refetchInterval: 5_000,
  })
  const account = useQuery({
    queryKey: ['autopilot', 'exchange'],
    queryFn: fetchExchangeAccount,
    refetchInterval: 30_000,
  })
  const today = dayOf(now)
  const venue = useQuery({ queryKey: VENUE_KEY, queryFn: fetchVenue, refetchInterval: 30_000 })
  // The same trades as Trades › 7 days, so both pages show the same numbers (ADR-0164).
  const week = useQuery({
    queryKey: ['autopilot', 'trades', 'week', today, venue.data?.venue],
    queryFn: () =>
      fetchTrades(MOST_TRADES, filterRange({ preset: '7d' }, today), venue.data?.venue),
    enabled: !venue.isPending,
    refetchInterval: 60_000,
  })
  const ready = useQuery({
    queryKey: ['insights', 'ready-trades', 'all'],
    queryFn: () => fetchReadyTrades(),
    refetchInterval: 30_000,
  })
  const sizes = useQuery({
    queryKey: ['autopilot', 'size-by-results'],
    queryFn: fetchSizeByResults,
    refetchInterval: 60_000,
  })
  const limits = useQuery({
    queryKey: ['discipline', 'settings'],
    queryFn: fetchDisciplineSettings,
  })

  const all = trades.data ?? []
  const unconfirmed = all.find((t) => t.status === 'UNCONFIRMED' || t.status === 'PLACING')
  const pending = unconfirmed !== undefined
  const active = all.filter((t) => ACTIVE.has(t.status))
  const closed = all.filter((t) => t.status === 'CLOSED').slice(0, RECENT_CLOSED)
  const priceOf = (symbol: string) => {
    const p = Number(book[symbol]?.ticker?.lastPrice)
    return Number.isFinite(p) ? p : null
  }
  const pnls = active.map((t) =>
    livePnl(t, priceOf(t.symbol), instruments[t.symbol]?.contractValue),
  )
  // U02: only priced trades are summed; the rest are counted, never taken as zero.
  const open = openResult(pnls.map((p) => p?.usd))
  const won = week.data && closedSummary(week.data)
  // More trades than one answer holds: say so instead of showing a part as the whole.
  const partial = (week.data?.length ?? 0) >= MOST_TRADES ? `newest ${MOST_TRADES}, ` : ''
  const balance = balanceView(account.data, account.isError)

  const riskUnknown = status.isError || !status.data || now - status.dataUpdatedAt > 30000
  const exposureUnknown = trades.isError || !trades.data || now - trades.dataUpdatedAt > 20000
  const planUnknown =
    ready.isError ||
    !ready.data ||
    now - ready.dataUpdatedAt > 60000 ||
    ready.dataUpdatedAt > now + 1000
  const plans = planUnknown ? [] : (ready.data ?? [])
  const observations = plans.map((t) => ({ trade: t, watch: observePlan(t, live, now) }))
  const attention = observations.find((x) => x.watch.warning || x.watch.expired)
  const running = exposureUnknown
    ? null
    : active.map((trade, i) => ({
        trade,
        pnl: pnls[i],
        fresh:
          trade.status === 'OPEN' ? positionQuote(live, trade.symbol, now, trade.openedAt) : null,
        tickSize: instruments[trade.symbol]?.tickSize,
      }))
  // Only what needs a look is listed; a page that is still loading is not a problem yet.
  const alerts: Alert[] = []
  if (status.data && !riskUnknown) {
    alerts.push(...statusAlerts(status.data, hours))
  }
  if (exposureUnknown && !trades.isPending) {
    alerts.push({
      title: 'Trades not confirmed',
      text: 'The list may be out of date. Check your positions on Delta.',
      to: '/positions',
    })
  } else if (unconfirmed) {
    alerts.push({
      title: 'An order is not confirmed yet',
      text: 'Open the trade to check it.',
      to: tradePath(unconfirmed.id),
    })
  }
  if (attention) {
    alerts.push({
      title: `${assetName(attention.trade.symbol)} trade idea`,
      text: attention.watch.message,
      to: `/markets/${attention.trade.symbol}`,
    })
  }
  for (const group of smallerGroups(sizes.data)) {
    alerts.push({ title: group.title, text: group.text, to: '/positions' })
  }
  const loose = looseLimitsTitle(looseLimits(limits.data?.settings).length)
  if (loose) {
    alerts.push({
      title: loose,
      text: status.data
        ? `The day stops only after losing ${formatUsd(status.data.meters.lossLimit)}.`
        : 'Your choice; see how far each one is from the standard.',
      to: '/settings/discipline',
    })
  }
  return (
    <div className="home-grid">
      <WorkspaceTitle area="Trading workspace" title="Home">
        <time className="text-xs font-medium text-slate-400" dateTime={new Date(now).toISOString()}>
          {new Date(now).toLocaleDateString(undefined, {
            weekday: 'long',
            day: 'numeric',
            month: 'long',
            year: 'numeric',
          })}
        </time>
      </WorkspaceTitle>

      <RightNow
        status={riskUnknown ? null : (status.data ?? null)}
        loading={status.isPending}
        trades={running}
        tradesLoading={trades.isPending}
        together={!exposureUnknown && active.length > 1 ? open : null}
        pending={pending}
        plans={planUnknown ? null : observations}
        alerts={alerts}
        now={now}
      />
      <dl className="surface metric-strip grid grid-cols-2 lg:grid-cols-4">
        <Kpi
          label="Today"
          value={status.data ? formatSignedUsd(status.data.meters.pnlToday) : '–'}
          tone={moneyTone(status.data?.meters.pnlToday)}
          hint={
            status.data
              ? `${status.data.meters.tradesToday} of ${status.data.meters.maxTrades} trades, after fees`
              : undefined
          }
        />
        <Kpi
          label="Last 7 days"
          value={won ? formatSignedUsd(won.net) : '–'}
          tone={moneyTone(won?.net)}
          hint={
            won
              ? `${partial}${won.count} trade${won.count === 1 ? '' : 's'}, after fees`
              : undefined
          }
          to="/positions?dates=7d"
        />
        <Kpi
          label="Trades won, 7 days"
          value={won ? wonShare(won) : '–'}
          hint={won && `${partial}${wonCount(won)}, after fees`}
          to="/positions?dates=7d"
        />
        <Kpi
          label="Balance"
          value={balance.value === null ? '–' : formatUsd(balance.value)}
          hint={balance.hint}
        />
      </dl>

      <NewsNowCard markets={DELTA_MARKETS} now={now} calendarLink="/autopilot/news" />
      <FormingCard
        now={now}
        venue={venue.data?.venue}
        active={exposureUnknown ? null : active}
        priceOf={priceOf}
        tickOf={(symbol) => instruments[symbol]?.tickSize}
      />
      <EarnersCard
        now={now}
        venue={venue.data?.venue}
        active={exposureUnknown ? null : active}
        priceOf={priceOf}
        tickOf={(symbol) => instruments[symbol]?.tickSize}
      />
      <PracticeCard account="DELTA" />
      <MarketPulse now={now} />

      {plans.length > 0 && (
        <Card title="AI waiting trades" link={{ to: '/markets', label: 'See on chart' }}>
          <OpportunityQueue
            plans={plans}
            live={live}
            updatedAt={ready.dataUpdatedAt}
            instruments={instruments}
          />
        </Card>
      )}
      <div className="grid items-start gap-4 lg:grid-cols-2">
        <Card title="Last trades" link={{ to: '/positions', label: 'All trades' }}>
          {closed.length === 0 ? (
            <p className="text-sm text-slate-400">
              {trades.isPending
                ? 'Loading…'
                : trades.isError
                  ? 'Could not load the trades.'
                  : 'No closed trades yet.'}
            </p>
          ) : (
            <ul className="divide-y divide-slate-800/80 text-sm">
              {closed.map((t) => (
                <li
                  key={t.id}
                  className={`-mx-2 flex items-center gap-3 rounded px-2 py-2 ${OPENS_CLASS}`}
                  {...openOnClick(tradePath(t.id))}
                >
                  <SideBadge sell={t.direction === 'SHORT'} />
                  <Link to={tradePath(t.id)} className="font-medium hover:underline">
                    {assetName(t.symbol)}
                  </Link>
                  <RealMoneyBadge venue={t.venue} />
                  {t.exitReason && (
                    <span className="hidden truncate text-xs text-slate-400 sm:inline">
                      {EXIT_REASON_LABELS[t.exitReason]}
                    </span>
                  )}
                  <span className="ml-auto flex items-center gap-3">
                    <span
                      className={`font-semibold whitespace-nowrap tabular-nums ${moneyTone(Number(t.pnl))}`}
                    >
                      {t.pnl == null ? '' : formatSignedUsd(Number(t.pnl))}
                    </span>
                    <span className="w-13 text-right text-xs whitespace-nowrap text-slate-500">
                      {formatAge(t.closedAt, now)}
                    </span>
                  </span>
                </li>
              ))}
            </ul>
          )}
        </Card>
        <GamePlanCard />
      </div>
      <RunningTestsCard now={now} />
    </div>
  )
}

/** One big number with a small line under it. */
function Kpi({
  label,
  value,
  hint,
  tone = '',
  to,
}: {
  label: string
  value: string
  hint?: string
  tone?: string
  /** The page with the trades behind the number. */
  to?: string
}) {
  return (
    <div className="metric">
      <dt className="text-xs text-slate-400">
        {to ? (
          <Link to={to} className="hover:underline">
            {label}
          </Link>
        ) : (
          label
        )}
      </dt>
      <dd className={`mt-1 text-2xl font-semibold tabular-nums ${tone}`}>{value}</dd>
      {hint && <dd className="mt-0.5 text-xs text-slate-500">{hint}</dd>}
    </div>
  )
}

/** A card with a title and an optional "see more" link. */
function Card({
  title,
  link,
  className = '',
  children,
}: {
  title: string
  link?: { to: string; label: string }
  className?: string
  children: ReactNode
}) {
  return (
    <section aria-label={title} className={`surface home-panel p-4 ${className}`}>
      <div className="mb-2 flex items-center justify-between gap-2">
        <h2 className="card-title">{title}</h2>
        {link && (
          <Link to={link.to} className="text-sm text-sky-300 hover:underline">
            {link.label} →
          </Link>
        )}
      </div>
      {children}
    </section>
  )
}
