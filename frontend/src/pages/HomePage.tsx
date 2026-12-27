import { WorkspaceTitle } from '../components/Workspace'
import { observePlan } from '../lib/planObservation'
import { useQuery } from '@tanstack/react-query'
import type { ReactNode } from 'react'
import { Link } from 'react-router'
import { fetchExchangeAccount, fetchTrades } from '../api/autopilotApi'
import type { AutopilotStatus, Trade } from '../api/autopilotTypes'
import { fetchReadyTrades, fetchScorecard } from '../api/insightsApi'
import { fetchTradingMoods, MOOD_KEY } from '../api/moodApi'
import { fetchSizeByResults } from '../api/sizeByResultsApi'
import { MarketPulse } from '../components/MarketPulse'
import { MarketClosedNote } from '../components/MarketClosedNote'
import { GamePlanCard } from '../components/GamePlanCard'
import { RealMoneyBadge } from '../components/RealMoneyBadge'
import { SideBadge } from '../components/SideBadge'
import { StrategyLine } from '../components/StrategyLine'
import { TradeLadder } from '../components/TradeLadder'
import { useAutopilotStatus } from '../hooks/useAutopilotStatus'
import { useInstruments } from '../hooks/useInstruments'
import { useMarketClosures } from '../hooks/useMarketClosures'
import { useNow } from '../hooks/useNow'
import { useSharedLivePrices } from '../hooks/useSharedLivePrices'
import { OpportunityQueue } from '../components/OpportunityQueue'
import { assetName, formatUsd } from '../lib/decisions'
import {
  lossToday,
  meterFraction,
  recoveryLine,
  STATE_LABELS,
  stateTone,
  TONE_CLASS,
} from '../lib/discipline'
import { formatAge, formatPriceToTick } from '../lib/format'
import { formatSignedUsd, livePnl, moneyTone } from '../lib/money'
import {
  pointsTone,
  RESULT_LABELS,
  RESULT_TONES,
  shortName,
  signedPoints,
  winRateText,
} from '../lib/scorecard'
import { currentMoodText } from '../lib/moods'
import { balanceView, openResult, pointsByMarket } from '../lib/home'
import { holidayLine } from '../lib/quietMarkets'
import { smallerGroups } from '../lib/sizeByResults'
import { positionQuote } from '../lib/positionQuote'
import { EXIT_REASON_LABELS, finalTarget } from '../lib/trades'

/** Statuses that count as "on now": waiting for the entry, or open. */
const ACTIVE: ReadonlySet<Trade['status']> = new Set(['WAITING_FOR_ENTRY', 'OPEN'])
/** Closed trades shown at the bottom. */
const RECENT_CLOSED = 5
/** Latest calls shown. */
const RECENT_CALLS = 5

/**
 * Home (/, ADR-0042, reordered in ADR-0123): "how am I doing right now?" on one screen. While a
 * market is closed, a note on top says until when (ADR-0119, amendment 1). Anything
 * that needs a look comes first and is left out when all is well; then four big numbers (today's
 * result, open trades' live result, balance, the AI's win rate this week), live prices, the open
 * trades with their profit or loss at the live price, today's limits, the AI's waiting trades and
 * latest calls, and recently closed trades. Every block links to the page with the full detail.
 */
export function HomePage() {
  const now = useNow(1_000)
  const live = useSharedLivePrices()
  const { book } = live
  const instruments = useInstruments()
  const closures = useMarketClosures()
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
  // Only what needs a look is listed; a page that is still loading is not a problem yet.
  const alerts: { title: string; text: string; to: string }[] = []
  if (riskUnknown && !status.isPending) {
    alerts.push({
      title: 'Autopilot status not confirmed',
      text: 'Its limits could not be read just now.',
      to: '/review/risk',
    })
  } else if (status.data && status.data.state !== 'ACTIVE') {
    alerts.push({
      title: STATE_LABELS[status.data.state],
      text: status.data.reasons[0] ?? 'No new trades for now.',
      to: '/autopilot',
    })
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

      <MarketClosedNote closures={closures} />
      {alerts.length > 0 && (
        <nav aria-label="Needs a look" className="attention-list">
          {alerts.map((alert) => (
            <Link key={alert.title} to={alert.to}>
              <b className="font-semibold">{alert.title}</b>
              <span>{alert.text}</span>
            </Link>
          ))}
        </nav>
      )}
      <dl className="surface metric-strip grid grid-cols-2 lg:grid-cols-4">
        <Kpi
          label="Today"
          value={status.data ? formatSignedUsd(status.data.meters.pnlToday) : '–'}
          tone={moneyTone(status.data?.meters.pnlToday)}
          hint={
            status.data
              ? `${status.data.meters.tradesToday} trade${status.data.meters.tradesToday === 1 ? '' : 's'} today, after fees`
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

      <div className="grid items-start gap-4 lg:grid-cols-[minmax(0,1.8fr)_minmax(0,1fr)]">
        <div className="grid min-w-0 grid-cols-1 gap-4">
          <Card title="Open trades" link={{ to: '/positions', label: 'All trades' }}>
            {exposureUnknown ? (
              <p className="text-sm text-slate-400">
                {trades.isError || trades.data
                  ? 'Verify positions · data unavailable or out of date'
                  : 'Loading positions…'}
              </p>
            ) : active.length === 0 ? (
              pending ? (
                <Link className="text-sm text-amber-300" to="/positions">
                  Execution pending · verify orders
                </Link>
              ) : (
                <p className="text-sm text-slate-400">
                  No open trades or orders waiting for entry.
                </p>
              )
            ) : (
              <ul className="divide-y divide-slate-800/80">
                {active.map((t, i) => (
                  <OpenTradeRow
                    key={t.id}
                    trade={t}
                    pnl={pnls[i]}
                    price={priceOf(t.symbol)}
                    fresh={
                      t.status === 'OPEN' ? positionQuote(live, t.symbol, now, t.openedAt) : null
                    }
                    tickSize={instruments[t.symbol]?.tickSize}
                  />
                ))}
              </ul>
            )}
          </Card>
          <Card title="AI waiting trades" link={{ to: '/markets', label: 'See on chart' }}>
            {ready.isPending ? (
              <p>Loading plans…</p>
            ) : ready.isError ? (
              <p role="alert" className="text-amber-300">
                Waiting plans unavailable
              </p>
            ) : now - ready.dataUpdatedAt > 60000 || ready.dataUpdatedAt > now + 1000 ? (
              <p className="text-amber-300">Waiting plans out of date</p>
            ) : !ready.data?.length ? (
              <p className="text-sm text-slate-400">No waiting plans in the latest update.</p>
            ) : (
              <OpportunityQueue
                plans={ready.data}
                live={live}
                updatedAt={ready.dataUpdatedAt}
                instruments={instruments}
              />
            )}
          </Card>
        </div>
        <div className="grid min-w-0 grid-cols-1 gap-4">
          {status.data && <LimitsCard status={status.data} />}
          <Card title="Latest AI calls" link={{ to: '/autopilot', label: 'All calls' }}>
            {(scorecard.data?.predictions ?? []).length === 0 ? (
              <p className="text-sm text-slate-400">No calls in the last 7 days yet.</p>
            ) : (
              <ul className="divide-y divide-slate-800/80 text-sm">
                {scorecard.data!.predictions.slice(0, RECENT_CALLS).map((p) => (
                  <li
                    key={p.decisionId}
                    className="flex flex-wrap items-center gap-x-2 gap-y-1 py-2"
                  >
                    <SideBadge sell={p.direction === 'SHORT'} />
                    <span className="font-medium whitespace-nowrap">
                      {shortName(p.symbol)} at {p.entry.toLocaleString('en-US')}
                    </span>
                    <span className="ml-auto flex items-center gap-2">
                      <span
                        className={`font-semibold whitespace-nowrap tabular-nums ${pointsTone(p.points)}`}
                      >
                        {p.points === null ? '' : signedPoints(p.points)}
                      </span>
                      <span className={`rounded px-1.5 py-0.5 text-xs ${RESULT_TONES[p.result]}`}>
                        {RESULT_LABELS[p.result]}
                      </span>
                      <span className="w-13 text-right text-xs whitespace-nowrap text-slate-500">
                        {formatAge(p.madeAt, now)}
                      </span>
                    </span>
                  </li>
                ))}
              </ul>
            )}
          </Card>
          <Card title="Recently closed" link={{ to: '/positions', label: 'All trades' }}>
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
        </div>
      </div>
      <GamePlanCard />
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

/** An open or waiting trade with its result at the live price. */
function OpenTradeRow({
  trade: t,
  pnl,
  price,
  fresh,
  tickSize,
}: {
  trade: Trade
  pnl: ReturnType<typeof livePnl>
  price: number | null
  /** The price when it is new enough to place on the trade's line, else null. */
  fresh: number | null
  tickSize?: string
}) {
  const fmt = (v: string | number | null) =>
    formatPriceToTick(v == null ? null : String(v), tickSize)
  const stop = t.plan?.stopNow ?? t.stopPrice
  return (
    <li className="grid grid-cols-[auto_1fr_auto] items-center gap-x-3 gap-y-1 py-3 text-sm">
      <span className="col-start-1 self-start pt-px">
        <SideBadge sell={t.direction === 'SHORT'} />
      </span>
      <Link to={`/markets/${t.symbol}`} className="font-medium hover:underline">
        {assetName(t.symbol)} · {t.filledContracts || t.contracts} contracts
      </Link>
      <span className="text-right">
        {pnl ? (
          <span className={`font-semibold tabular-nums ${moneyTone(pnl.usd ?? pnl.points)}`}>
            {pnl.usd != null ? formatSignedUsd(pnl.usd) : ''} ({signedPoints(pnl.points)})
          </span>
        ) : (
          <span className="text-xs text-slate-400">Waiting for entry</span>
        )}
      </span>
      <span className="col-span-2 col-start-2 text-xs text-slate-400 tabular-nums">
        Entry {fmt(t.entryPrice ?? t.plannedEntry)} · Now {fmt(price)} · Stop {fmt(stop)} · TP{' '}
        {fmt(finalTarget(t))}
      </span>
      <StrategyLine strategy={t.strategy} small className="col-span-2 col-start-2" />
      <div className="col-span-2 col-start-2">
        <TradeLadder trade={t} last={fresh} />
      </div>
    </li>
  )
}

/** Can it trade, and how much of today's limits is used. */
function LimitsCard({ status }: { status: AutopilotStatus }) {
  const m = status.meters
  const loss = lossToday(m.pnlToday)
  const rows = [
    {
      label: 'Loss today',
      used: loss,
      limit: m.lossLimit,
      text: `${formatUsd(loss)} of ${formatUsd(m.lossLimit)}`,
    },
    {
      label: 'Trades today',
      used: m.tradesToday,
      limit: m.maxTrades,
      text: `${m.tradesToday} of ${m.maxTrades}`,
    },
    {
      label: 'Open trades',
      used: m.openPositions,
      limit: m.maxOpenPositions,
      text: `${m.openPositions} of ${m.maxOpenPositions}`,
    },
    {
      label: 'Losses in a row',
      used: m.lossStreak,
      limit: m.lossStreakLimit,
      text: `${m.lossStreak} of ${m.lossStreakLimit}`,
    },
  ]
  return (
    <Card title="Autopilot" link={{ to: '/autopilot', label: 'Details' }}>
      <p
        className={`rounded-lg border px-3 py-2 text-sm font-semibold ${TONE_CLASS[stateTone(status.state)]}`}
      >
        {STATE_LABELS[status.state]}
        <span className="ml-2 font-normal opacity-80">
          {status.mode === 'EXCHANGE' ? 'Orders go to Delta' : 'Practice only'}
        </span>
      </p>
      <HolidayBanner status={status} />
      <RecoveryBanner status={status} />
      <SmallerTradesBanner />
      <ul className="mt-3 space-y-2.5 text-sm">
        {rows.map((r) => {
          const f = meterFraction(r.used, r.limit)
          const colour = f >= 1 ? 'bg-rose-500' : f >= 0.5 ? 'bg-amber-400' : 'bg-emerald-500'
          return (
            <li key={r.label}>
              <div className="flex justify-between text-xs">
                <span className="text-slate-400">{r.label}</span>
                <span className="text-slate-200 tabular-nums">{r.text}</span>
              </div>
              <div className="mt-1 h-1.5 rounded-full bg-slate-800" aria-hidden>
                <div className={`h-1.5 rounded-full ${colour}`} style={{ width: `${f * 100}%` }} />
              </div>
            </li>
          )
        })}
      </ul>
      <MoodLine />
    </Card>
  )
}

/** The trading mood in one line (ADR-0132), with the way to change it. Hidden until it is known. */
function MoodLine() {
  const moods = useQuery({ queryKey: MOOD_KEY, queryFn: fetchTradingMoods })
  if (!moods.data) {
    return null
  }
  return (
    <p className="mt-3 flex justify-between gap-2 border-t border-slate-800 pt-3 text-xs">
      <span className="text-slate-400">
        Trading mood: <span className="text-slate-200">{currentMoodText(moods.data)}</span>
      </span>
      <Link to="/settings/discipline" className="text-sky-300 hover:underline">
        Change
      </Link>
    </p>
  )
}

/** Markets that trade smaller because they lost lately (ADR-0138). Hidden when there are none. */
function SmallerTradesBanner() {
  const sizes = useQuery({
    queryKey: ['autopilot', 'size-by-results'],
    queryFn: fetchSizeByResults,
    refetchInterval: 60_000,
  })
  return smallerGroups(sizes.data).map((g) => (
    <div
      key={g.key}
      role="status"
      aria-label={g.title}
      className="mt-3 rounded-lg border border-slate-700 bg-slate-800/40 px-3 py-2 text-sm text-slate-200"
    >
      <p className="font-semibold">{g.title}</p>
      <p className="mt-0.5 text-xs text-slate-400">{g.text}</p>
    </div>
  ))
}

/** The holiday guard (ADR-0119): why trades are smaller or paused today. Hidden otherwise. */
function HolidayBanner({ status }: { status: AutopilotStatus }) {
  const line = holidayLine(status.holiday)
  // A holiday that pauses trading is already in the market-closed note on top.
  if (!line || status.holiday?.action === 'PAUSE') {
    return null
  }
  return (
    <p
      role="status"
      aria-label="Holiday"
      className="mt-3 rounded-lg border border-amber-500/40 bg-amber-500/10 px-3 py-2 text-sm text-amber-100"
    >
      {line}
    </p>
  )
}

/**
 * "Recovery mode" (ADR-0110): shown on Home only while the drawdown brake halves the size, so the
 * trader sees at a glance why trades are smaller and when full size comes back.
 */
function RecoveryBanner({ status }: { status: AutopilotStatus }) {
  const line = recoveryLine(status.recovery, formatUsd)
  if (!line?.recovering) {
    return null
  }
  return (
    <div
      role="status"
      aria-label="Recovery mode"
      className="mt-3 rounded-lg border border-amber-500/40 bg-amber-500/10 px-3 py-2 text-sm text-amber-100"
    >
      <p className="font-semibold">Recovery mode · half size</p>
      <p className="mt-0.5 text-xs text-amber-200/90">
        {line.text.replace(/^Recovery mode: the/, 'The')}
      </p>
    </div>
  )
}
