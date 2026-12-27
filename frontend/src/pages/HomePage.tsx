import { WorkspaceTitle } from '../components/Workspace'
import { observePlan } from '../lib/planObservation'
import { useQuery } from '@tanstack/react-query'
import type { ReactNode } from 'react'
import { Link } from 'react-router'
import { fetchDisciplineSettings, fetchExchangeAccount, fetchTrades } from '../api/autopilotApi'
import type { Trade } from '../api/autopilotTypes'
import { fetchReadyTrades, fetchScorecard } from '../api/insightsApi'
import { fetchSizeByResults } from '../api/sizeByResultsApi'
import { MarketPulse } from '../components/MarketPulse'
import { GamePlanCard } from '../components/GamePlanCard'
import { RightNow, type Alert } from '../components/RightNow'
import { RealMoneyBadge } from '../components/RealMoneyBadge'
import { SideBadge } from '../components/SideBadge'
import { useAutopilotStatus } from '../hooks/useAutopilotStatus'
import { useInstruments } from '../hooks/useInstruments'
import { useMarketHours } from '../hooks/useMarketHours'
import { useNow } from '../hooks/useNow'
import { useSharedLivePrices } from '../hooks/useSharedLivePrices'
import { OpportunityQueue } from '../components/OpportunityQueue'
import { assetName, formatUsd } from '../lib/decisions'
import { looseLimits, looseLimitsTitle } from '../lib/discipline'
import { formatAge } from '../lib/format'
import { formatSignedUsd, livePnl, moneyTone } from '../lib/money'
import { winRateText } from '../lib/scorecard'
import { balanceView, openResult, pointsByMarket } from '../lib/home'
import { smallerGroups } from '../lib/sizeByResults'
import { statusAlerts } from '../lib/rightNow'
import { positionQuote } from '../lib/positionQuote'
import { EXIT_REASON_LABELS } from '../lib/trades'

/** Statuses that count as "on now": waiting for the entry, or open. */
const ACTIVE: ReadonlySet<Trade['status']> = new Set(['WAITING_FOR_ENTRY', 'OPEN'])
/** Closed trades shown at the bottom. */
const RECENT_CLOSED = 5

/**
 * Home (/, ADR-0042, ADR-0123, ADR-0162): "what is it doing, and how am I doing?" on one screen.
 * The "Right now" panel answers the first: the true state, what is running, what comes next and
 * what needs a look. Then four big numbers, live prices, the AI's waiting trades when there are
 * any, the last trades and today's plan. Every block links to the page with the full detail.
 */
export function HomePage() {
  const now = useNow(1_000)
  const live = useSharedLivePrices()
  const { book } = live
  const instruments = useInstruments()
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
  const scorecard = useQuery({
    queryKey: ['insights', 'scorecard', 7],
    queryFn: () => fetchScorecard(7),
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
  const pending = all.some((t) => t.status === 'UNCONFIRMED' || t.status === 'PLACING')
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
  const openUsd = open.usd
  const week = scorecard.data?.lines.find((l) => l.symbol === 'ALL') ?? scorecard.data?.lines[0]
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
  } else if (pending) {
    alerts.push({
      title: 'An order is not confirmed yet',
      text: 'Check it on the Trades page.',
      to: '/positions',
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
          label="Open trades now"
          value={
            exposureUnknown
              ? '–'
              : active.length === 0
                ? pending
                  ? 'Pending'
                  : 'None'
                : openUsd === null
                  ? 'Unknown'
                  : formatSignedUsd(openUsd)
          }
          tone={moneyTone(openUsd)}
          hint={
            exposureUnknown
              ? undefined
              : active.length === 0
                ? pending
                  ? 'Verify orders'
                  : 'Nothing running'
                : open.unpriced > 0
                  ? `${active.length} running; ${open.unpriced} without a live price yet, left out`
                  : `${active.length} running, at live prices, before fees`
          }
        />
        <Kpi
          label="Balance"
          value={balance.value === null ? '–' : formatUsd(balance.value)}
          hint={balance.hint}
        />
        <Kpi
          label="AI win rate, 7 days"
          value={week ? winRateText(week) : '–'}
          tone=""
          // Gold and Bitcoin points are different sizes, so they are shown apart, never summed.
          hint={
            week
              ? [`${week.calls} calls`, pointsByMarket(scorecard.data?.lines ?? [])]
                  .filter(Boolean)
                  .join(' · ')
              : undefined
          }
        />
      </dl>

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
            <p className="text-sm text-slate-400">No closed trades yet.</p>
          ) : (
            <ul className="divide-y divide-slate-800/80 text-sm">
              {closed.map((t) => (
                <li key={t.id} className="flex items-center gap-3 py-2">
                  <SideBadge sell={t.direction === 'SHORT'} />
                  <span className="font-medium">{assetName(t.symbol)}</span>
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
    </div>
  )
}

/** One big number with a small line under it. */
function Kpi({
  label,
  value,
  hint,
  tone = '',
  extraTone = '',
}: {
  label: string
  value: string
  hint?: string
  tone?: string
  /** Colour of the hint, for example green when the points are up. */
  extraTone?: string
}) {
  return (
    <div className="metric">
      <dt className="text-xs text-slate-400">{label}</dt>
      <dd className={`mt-1 text-2xl font-semibold tabular-nums ${tone}`}>{value}</dd>
      {hint && <dd className={`mt-0.5 text-xs ${extraTone || 'text-slate-500'}`}>{hint}</dd>}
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
