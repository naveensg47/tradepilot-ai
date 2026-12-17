import { useQuery } from '@tanstack/react-query'
import type { ReactNode } from 'react'
import { Link } from 'react-router'
import { fetchExchangeAccount, fetchTrades } from '../api/autopilotApi'
import type { AutopilotStatus, Trade } from '../api/autopilotTypes'
import { fetchReadyTrades, fetchScorecard } from '../api/insightsApi'
import { GamePlanCard } from '../components/GamePlanCard'
import { SideBadge } from '../components/SideBadge'
import { useAutopilotStatus } from '../hooks/useAutopilotStatus'
import { useInstruments } from '../hooks/useInstruments'
import { useNow } from '../hooks/useNow'
import { useSharedLivePrices } from '../hooks/useSharedLivePrices'
import { PlanDetails, PlanWatch } from '../components/PlanWatch'
import { assetName, formatUsd } from '../lib/decisions'
import { lossToday, meterFraction, STATE_LABELS, stateTone, TONE_CLASS } from '../lib/discipline'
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
import { balanceView, openResult, pointsByMarket } from '../lib/home'
import { tradeResult } from '../lib/trades'

/** Statuses that count as "on now": waiting for the entry, or open. */
const ACTIVE: ReadonlySet<Trade['status']> = new Set(['WAITING_FOR_ENTRY', 'OPEN'])
/** Closed trades shown at the bottom. */
const RECENT_CLOSED = 5
/** Latest calls shown. */
const RECENT_CALLS = 5

/**
 * Home (/, ADR-0042): "how am I doing right now?" on one screen. Four big numbers (today's
 * result, open trades' live result, balance, the AI's win rate this week), live prices, the open
 * trades with their profit or loss at the live price, today's limits, the AI's waiting trades and
 * latest calls, and recently closed trades. Every block links to the page with the full detail.
 */
export function HomePage() {
  const now = useNow(15_000)
  const live = useSharedLivePrices()
  const { book } = live
  const instruments = useInstruments()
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

  return (
    <div className="space-y-5">
      <div className="flex flex-wrap items-baseline justify-between gap-2">
        <h1 className="text-2xl font-bold">Home</h1>
        <PriceStrip />
      </div>

      <dl className="grid grid-cols-2 gap-3 lg:grid-cols-4">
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
            active.length === 0 ? 'None' : openUsd === null ? 'Unknown' : formatSignedUsd(openUsd)
          }
          tone={moneyTone(openUsd)}
          hint={
            active.length === 0
              ? 'Nothing running'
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

      <GamePlanCard />

      <div className="grid items-start gap-4 xl:grid-cols-3">
        <Card
          title="Open trades"
          link={{ to: '/positions', label: 'All trades' }}
          className="xl:col-span-2"
        >
          {active.length === 0 ? (
            <p className="text-sm text-slate-400">
              No trades running. The autopilot opens one when the market gives a setup.
            </p>
          ) : (
            <ul className="divide-y divide-slate-800/80">
              {active.map((t, i) => (
                <OpenTradeRow
                  key={t.id}
                  trade={t}
                  pnl={pnls[i]}
                  price={priceOf(t.symbol)}
                  tickSize={instruments[t.symbol]?.tickSize}
                />
              ))}
            </ul>
          )}
        </Card>
        {status.data && <LimitsCard status={status.data} />}
      </div>

      <div className="grid items-start gap-4 xl:grid-cols-2">
        <Card title="AI waiting trades" link={{ to: '/markets', label: 'See on chart' }}>
          {ready.isPending ? (
            <p>Loading plans…</p>
          ) : ready.isError ? (
            <p role="alert" className="text-amber-300">
              Waiting plans unavailable
            </p>
          ) : now - ready.dataUpdatedAt > 60000 ? (
            <p className="text-amber-300">Waiting plans out of date</p>
          ) : !ready.data?.length ? (
            <p className="text-sm text-slate-400">No waiting plans in the latest update.</p>
          ) : (
            <>
              <p className="text-xs text-slate-400">
                Updated {formatAge(new Date(ready.dataUpdatedAt).toISOString(), now)} · Subject to
                risk checks
              </p>
              <ul className="mt-3 space-y-3">
                {ready.data.map((r) => (
                  <li
                    key={r.id}
                    className="rounded-lg border border-slate-800 bg-slate-950/70 p-3 text-sm"
                  >
                    <div className="flex flex-wrap items-center gap-2">
                      <SideBadge sell={r.direction === 'SHORT'} />
                      <Link className="font-semibold hover:underline" to={`/markets/${r.symbol}`}>
                        {assetName(r.symbol)}
                      </Link>
                      <span className="ml-auto font-mono text-xs text-slate-300">
                        AI {r.conviction}/5
                      </span>
                    </div>
                    <PlanWatch trade={r} live={live} tick={instruments[r.symbol]?.tickSize} />
                    <p className="mt-2 text-xs text-slate-300">{r.reason}</p>
                    <PlanDetails trade={r} />
                  </li>
                ))}
              </ul>
            </>
          )}
        </Card>
        <Card title="Latest AI calls" link={{ to: '/autopilot', label: 'All calls' }}>
          {(scorecard.data?.predictions ?? []).length === 0 ? (
            <p className="text-sm text-slate-400">No calls in the last 7 days yet.</p>
          ) : (
            <ul className="divide-y divide-slate-800/80 text-sm">
              {scorecard.data!.predictions.slice(0, RECENT_CALLS).map((p) => (
                <li key={p.decisionId} className="flex items-center gap-3 py-2">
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
                    <span className="w-16 text-right text-xs text-slate-500">
                      {formatAge(p.madeAt, now)}
                    </span>
                  </span>
                </li>
              ))}
            </ul>
          )}
        </Card>
      </div>

      <Card title="Recently closed" link={{ to: '/positions', label: 'All trades' }}>
        {closed.length === 0 ? (
          <p className="text-sm text-slate-400">No closed trades yet.</p>
        ) : (
          <ul className="divide-y divide-slate-800/80 text-sm">
            {closed.map((t) => (
              <li key={t.id} className="flex items-center gap-3 py-2">
                <SideBadge sell={t.direction === 'SHORT'} />
                <span className="font-medium">{assetName(t.symbol)}</span>
                <span className="hidden text-slate-400 sm:inline">{tradeResult(t).text}</span>
                <span className="ml-auto flex items-center gap-3">
                  <span className={`font-semibold tabular-nums ${moneyTone(Number(t.pnl))}`}>
                    {t.pnl == null ? '' : formatSignedUsd(Number(t.pnl))}
                  </span>
                  <span className="w-16 text-right text-xs text-slate-500">
                    {formatAge(t.closedAt, now)}
                  </span>
                </span>
              </li>
            ))}
          </ul>
        )}
      </Card>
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
    <div className="rounded-xl border border-slate-800 bg-slate-900/60 p-4">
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
    <section
      aria-label={title}
      className={`rounded-xl border border-slate-800 bg-slate-900/60 p-4 ${className}`}
    >
      <div className="mb-2 flex items-center justify-between gap-2">
        <h2 className="font-semibold">{title}</h2>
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
  tickSize,
}: {
  trade: Trade
  pnl: ReturnType<typeof livePnl>
  price: number | null
  tickSize?: string
}) {
  const fmt = (v: string | number | null) =>
    formatPriceToTick(v == null ? null : String(v), tickSize)
  const stop = t.plan?.stopNow ?? t.stopPrice
  return (
    <li className="grid grid-cols-[auto_1fr_auto] items-center gap-x-3 gap-y-0.5 py-2.5 text-sm">
      <span className="row-span-2">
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
      <span className="font-mono text-xs text-slate-400 tabular-nums">
        Entry {fmt(t.entryPrice ?? t.plannedEntry)} · Now {fmt(price)} · Stop {fmt(stop)} · TP{' '}
        {fmt(t.takeProfitPrice)}
      </span>
      <span />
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
          {status.mode === 'EXCHANGE' ? 'Delta testnet' : 'Practice'}
        </span>
      </p>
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
    </Card>
  )
}

/** Live price of every followed market, each a link to its chart. */
function PriceStrip() {
  const { book } = useSharedLivePrices()
  const instruments = useInstruments()
  return (
    <div className="flex flex-wrap gap-2">
      {Object.values(book).map((entry) =>
        entry?.ticker ? (
          <Link
            key={entry.ticker.symbol}
            to={`/markets/${entry.ticker.symbol}`}
            className="rounded-lg border border-slate-800 bg-slate-900/60 px-3 py-1.5 text-sm hover:border-slate-600"
          >
            <span className="text-slate-400">{assetName(entry.ticker.symbol)}</span>{' '}
            <span className="font-mono font-semibold tabular-nums">
              {formatPriceToTick(
                entry.ticker.lastPrice,
                instruments[entry.ticker.symbol]?.tickSize,
              )}
            </span>
          </Link>
        ) : null,
      )}
    </div>
  )
}
