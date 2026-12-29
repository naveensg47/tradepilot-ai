import { WorkspaceTitle, DeskLink } from '../components/Workspace'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { Link, useParams } from 'react-router'
import { fetchPreTradeChecks, fetchTrades, requestResume } from '../api/autopilotApi'
import type { AutopilotStatus, PreTradeCheck } from '../api/autopilotTypes'
import { AfterNewsCard } from '../components/AfterNewsCard'
import { DeltaAccountCard } from '../components/DeltaAccountCard'
import { TradingModeCard } from '../components/TradingModeCard'
import { NewsPart } from '../components/NewsPart'
import { MorningReportCard } from '../components/MorningReportCard'
import { OpeningBellCard } from '../components/OpeningBellCard'
import { DateFilterBar } from '../components/DateFilterBar'
import { SecondLookCard } from '../components/SecondLookCard'
import { ScorecardCard } from '../components/ScorecardCard'
import { WhyNoTradesCard } from '../components/WhyNoTradesCard'
import { awakeChip, lastSleepLine } from '../lib/keepAwake'
import { holidayLine } from '../lib/quietMarkets'
import { blockLabel } from '../lib/vetoes'
import { ApiError } from '../api/http'
import { ScoreBadge } from '../components/ScoreBadge'
import { PageTabs } from '../components/PageTabs'
import { AUTOPILOT_TABS } from '../lib/areas'
import { SectionHeader } from '../components/SectionHeader'
import { useMarketHours } from '../hooks/useMarketHours'
import { stateBadge } from '../lib/rightNow'
import { useAutopilotStatus } from '../hooks/useAutopilotStatus'
import { useDateFilter } from '../hooks/useDateFilter'
import { whenText } from '../lib/dateFilter'
import { useNow } from '../hooks/useNow'
import { tradePath } from '../lib/trades'
import { assetName, formatUsd } from '../lib/decisions'
import {
  EVENT_LABELS,
  formatClock,
  goodDayLine,
  recoveryLine,
  lossToday,
  meterFraction,
} from '../lib/discipline'
import { formatAge, formatDelay } from '../lib/format'
import { formatSignedUsd } from '../lib/money'
import { SetupGradeBadge } from '../components/SetupGradeBadge'
import { StrategyLine } from '../components/StrategyLine'

/**
 * Autopilot (/autopilot), in four parts with their own address (ADR-0165, ADR-0167). Now: may it trade, and
 * if not, why and until when; today's limits; why it was quiet; the morning report. Ideas: every
 * call the AI made and how it turned out (ADR-0036), and what the rules said to each. News: what
 * comes out this week and how far the same news moved prices before. Setup: where
 * orders go, test account or real money, and the extra moments it looks for trades.
 */
export function AutopilotPage() {
  const part = useParams().part
  const status = useAutopilotStatus()
  return (
    <div className="space-y-6">
      <WorkspaceTitle title="Autopilot" area="Trading controls">
        <DeskLink to="/settings/discipline">Limits</DeskLink>
      </WorkspaceTitle>
      <PageTabs label="Autopilot" tabs={AUTOPILOT_TABS} />
      {part === 'ideas' ? (
        <>
          <ScorecardCard />
          <DecisionFeed />
        </>
      ) : part === 'news' ? (
        <NewsPart />
      ) : part === 'setup' ? (
        <SetupPart status={status.data} />
      ) : (
        <>
          {status.isPending && <p className="text-slate-400">Loading…</p>}
          {status.error && <p className="text-rose-300">Could not load the autopilot status.</p>}
          {status.data && <StatusHero status={status.data} />}
          <WhyNoTradesCard />
          <MorningReportCard />
        </>
      )}
    </div>
  )
}

/** What is chosen once and then left alone: the account, where orders go, extra moments to look. */
function SetupPart({ status }: { status: AutopilotStatus | undefined }) {
  return (
    <>
      <div className="grid items-start gap-6 lg:grid-cols-2">
        <DeltaAccountCard />
        <TradingModeCard />
        <OpeningBellCard />
        <AfterNewsCard />
        <SecondLookCard />
      </div>
      {status && <History status={status} />}
    </>
  )
}

/** Dot colour of each status tone; the dot pulses while trading is allowed. */
const DOT_CLASS = {
  ok: 'bg-emerald-400',
  wait: 'bg-amber-400',
  stop: 'bg-rose-400',
  closed: 'bg-slate-400',
} as const

/** Tinted left panel of the status hero, by tone. */
const HERO_TINT = {
  ok: 'from-emerald-500/15 to-transparent text-emerald-200',
  wait: 'from-amber-500/15 to-transparent text-amber-100',
  stop: 'from-rose-500/15 to-transparent text-rose-100',
  closed: 'from-slate-700/40 to-transparent text-slate-100',
} as const

/**
 * The top of the page in one panel (ADR-0049): on the left the big answer (can it trade, why not,
 * until when, where orders go, whether prices are on time); on the right today's four limits as
 * ring gauges.
 */
function StatusHero({ status }: { status: AutopilotStatus }) {
  const now = useNow(30_000)
  const queryClient = useQueryClient()
  const resume = useMutation({
    mutationFn: requestResume,
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ['autopilot'] }),
  })
  // The same words and colour as the top bar: a closed market is not "Ready to trade" (ADR-0162).
  const { label, tone } = stateBadge(status, useMarketHours(), now)
  return (
    <section
      aria-label="Status"
      className="surface grid overflow-hidden lg:grid-cols-[minmax(0,2fr)_minmax(0,3fr)]"
    >
      <div className={`space-y-3 bg-gradient-to-br p-6 ${HERO_TINT[tone]}`}>
        <div className="flex items-center gap-3">
          <span className="relative flex size-3" aria-hidden="true">
            {tone === 'ok' && (
              <span
                className={`absolute inline-flex size-full animate-ping rounded-full opacity-60 ${DOT_CLASS[tone]}`}
              />
            )}
            <span className={`relative inline-flex size-3 rounded-full ${DOT_CLASS[tone]}`} />
          </span>
          <p className="text-2xl font-semibold tracking-tight">{label}</p>
        </div>
        {status.reasons.length > 0 && (
          <ul className="space-y-1 text-sm">
            {status.reasons.map((r) => (
              <li key={r}>{r}</li>
            ))}
          </ul>
        )}
        <GoodDayNote status={status} />
        <HolidayNote status={status} />
        <LastSleepNote status={status} now={now} />
        <RecoveryNote status={status} />
        {status.until && status.state !== 'KILLED' && (
          <p className="text-sm opacity-80">Until {formatClock(status.until, now)}</p>
        )}
        {status.state === 'KILLED' &&
          (status.resumeAt ? (
            <p className="text-sm">Starts again at {formatClock(status.resumeAt, now)}.</p>
          ) : (
            <button
              type="button"
              disabled={resume.isPending}
              onClick={() => resume.mutate()}
              className="rounded-md border border-slate-500 px-3 py-1 text-sm text-slate-100 hover:border-slate-300"
            >
              Ask to resume at midnight
            </button>
          ))}
        {resume.error && (
          <p role="alert" className="text-sm">
            {resume.error instanceof ApiError && resume.error.detail
              ? resume.error.detail
              : 'Could not ask to resume.'}
          </p>
        )}
        <div className="flex flex-wrap gap-2 pt-1 text-xs">
          <Link
            to="/autopilot/setup"
            className="rounded-full bg-slate-950/50 px-2.5 py-1 text-slate-300 ring-1 ring-slate-700/60 hover:text-white"
          >
            {status.mode === 'EXCHANGE' ? 'Orders go to Delta' : 'Practice: no orders sent'}
          </Link>
          <PricesChip status={status} />
          <AwakeChip status={status} />
        </div>
      </div>
      <TodayMeters status={status} />
    </section>
  )
}

/**
 * Protect a good day (ADR-0072): what happens once today is up, or that it has happened. Hidden
 * when the rule is off. Stop mode's lockout already shows as the main status and reason.
 */
function GoodDayNote({ status }: { status: AutopilotStatus }) {
  const line = goodDayLine(status.goodDay, formatUsd)
  if (!line || (line.protectedNow && status.goodDay?.action === 'STOP')) {
    return null
  }
  return (
    <p
      className={
        line.protectedNow
          ? 'rounded bg-emerald-500/10 p-2 text-sm text-emerald-200'
          : 'text-xs opacity-70'
      }
    >
      {line.text}
    </p>
  )
}

/**
 * The drawdown brake (ADR-0110): Recovery mode when it halves the size, otherwise a quiet line on
 * when it would start. Hidden when the brake is off.
 */
function RecoveryNote({ status }: { status: AutopilotStatus }) {
  const line = recoveryLine(status.recovery, formatUsd)
  if (!line) {
    return null
  }
  return (
    <p
      className={
        line.recovering
          ? 'rounded bg-amber-500/10 p-2 text-sm text-amber-200'
          : 'text-xs opacity-70'
      }
    >
      {line.text}
    </p>
  )
}

/** The holiday guard (ADR-0119): what changes today. Hidden on a normal day. */
function HolidayNote({ status }: { status: AutopilotStatus }) {
  const line = holidayLine(status.holiday)
  return line && <p className="rounded bg-amber-500/10 p-2 text-sm text-amber-200">{line}</p>
}

/** The Mac slept in the last day, so the autopilot was stopped (ADR-0133). Hidden otherwise. */
function LastSleepNote({ status, now }: { status: AutopilotStatus; now: number }) {
  const line = lastSleepLine(status.keepAwake, now)
  return line && <p className="rounded bg-amber-500/10 p-2 text-sm text-amber-200">{line}</p>
}

/** Today's limits as ring gauges. */
function TodayMeters({ status }: { status: AutopilotStatus }) {
  const m = status.meters
  const loss = lossToday(m.pnlToday)
  return (
    <div aria-label="Today" role="group" className="grid grid-cols-2 gap-px bg-slate-800/60">
      <Meter
        label="Loss today"
        value={`${formatUsd(loss)} of ${formatUsd(m.lossLimit)}`}
        fraction={meterFraction(loss, m.lossLimit)}
        hint={m.pnlToday > 0 ? `${formatSignedUsd(m.pnlToday)} today` : undefined}
      />
      <Meter
        label="Trades today"
        value={`${m.tradesToday} of ${m.maxTrades}`}
        fraction={meterFraction(m.tradesToday, m.maxTrades)}
      />
      <Meter
        label="Open trades"
        value={`${m.openPositions} of ${m.maxOpenPositions}`}
        fraction={meterFraction(m.openPositions, m.maxOpenPositions)}
      />
      <Meter
        label="Losses in a row"
        value={`${m.lossStreak} (break after ${m.lossStreakLimit})`}
        fraction={meterFraction(m.lossStreak, m.lossStreakLimit)}
      />
    </div>
  )
}

/** Radius of the ring gauge, in SVG units of a 40 x 40 box. */
const RING_R = 16
const RING_LENGTH = 2 * Math.PI * RING_R

/** One limit: a ring that fills green, then amber, then red as the limit gets close. */
function Meter({
  label,
  value,
  fraction,
  hint,
}: {
  label: string
  value: string
  fraction: number
  hint?: string
}) {
  const colour =
    fraction >= 1 ? 'text-rose-400' : fraction >= 0.5 ? 'text-amber-400' : 'text-emerald-400'
  return (
    <div className="flex items-center gap-3 bg-slate-900/80 p-4 sm:gap-4 sm:p-5">
      <svg
        role="meter"
        aria-label={label}
        aria-valuemin={0}
        aria-valuemax={100}
        aria-valuenow={Math.round(fraction * 100)}
        viewBox="0 0 40 40"
        className={`size-9 shrink-0 sm:size-12 -rotate-90 ${colour}`}
      >
        <circle
          cx="20"
          cy="20"
          r={RING_R}
          fill="none"
          strokeWidth="4"
          className="stroke-slate-800"
        />
        <circle
          cx="20"
          cy="20"
          r={RING_R}
          fill="none"
          strokeWidth="4"
          strokeLinecap="round"
          stroke="currentColor"
          strokeDasharray={`${Math.max(fraction, 0.001) * RING_LENGTH} ${RING_LENGTH}`}
        />
      </svg>
      <div className="min-w-0">
        <p className="text-xs text-slate-400">{label}</p>
        <p className="text-sm font-semibold text-slate-100 tabular-nums sm:text-lg">{value}</p>
        {hint && <p className="text-xs text-emerald-300">{hint}</p>}
      </div>
    </div>
  )
}

/** Whether prices are on time (latency watchdog), as a chip in the status panel. */
function PricesChip({ status }: { status: AutopilotStatus }) {
  const l = status.latency
  return l.state === 'HEALTHY' ? (
    <span className="rounded-full bg-slate-950/50 px-2.5 py-1 text-emerald-300 ring-1 ring-slate-700/60">
      Prices on time ({formatDelay(l.p95Ms)} delay)
    </span>
  ) : (
    <span className="rounded-full bg-amber-500/10 px-2.5 py-1 text-amber-200 ring-1 ring-amber-500/30">
      Prices: {l.reason ?? 'late'}
    </span>
  )
}

/** Whether the app keeps the Mac awake (ADR-0133). Hidden when there is nothing to keep awake. */
function AwakeChip({ status }: { status: AutopilotStatus }) {
  const chip = awakeChip(status.keepAwake)
  return (
    chip && (
      <span
        className={
          chip.ok
            ? 'rounded-full bg-slate-950/50 px-2.5 py-1 text-slate-300 ring-1 ring-slate-700/60'
            : 'rounded-full bg-amber-500/10 px-2.5 py-1 text-amber-200 ring-1 ring-amber-500/30'
        }
      >
        {chip.text}
      </span>
    )
  )
}

/** The most trades the backend sends at once. */
const MOST_TRADES = 200

/** Signals listed until the trader asks for all of them; fifty made the page very long on a phone. */
const SIGNALS_SHOWN = 10

/** Every signal and whether the rules let it through. */
function DecisionFeed() {
  const [showAll, setShowAll] = useState(false)
  const now = useNow(30_000)
  const dates = useDateFilter('signals')
  const limit = dates.active ? 200 : 50
  const checks = useQuery({
    queryKey: ['autopilot', 'checks', { limit, ...dates.range }],
    queryFn: () => fetchPreTradeChecks(limit, dates.range),
    refetchInterval: 30_000,
  })
  // The check does not carry the trade's number, so it is found by the idea both came from.
  const trades = useQuery({
    queryKey: ['autopilot', 'trades', MOST_TRADES],
    queryFn: () => fetchTrades(MOST_TRADES),
  })
  const tradeOf = (decisionId: number) => trades.data?.find((t) => t.decisionId === decisionId)?.id
  return (
    <section aria-label="Signals" className="surface space-y-3 p-5">
      <SectionHeader
        icon="pulse"
        title="Signals and what the rules said"
        subtitle="Each trade idea, and whether your limits let it through"
      />
      <DateFilterBar label="Signal dates" state={dates} />
      {checks.isPending && <p className="text-sm text-slate-400">Loading…</p>}
      {checks.error && <p className="text-sm text-rose-300">Could not load the signals.</p>}
      {dates.active && checks.isSuccess && (
        <p className="text-xs text-slate-400">
          {checks.data.length === 0
            ? `No signals ${dates.phrase}.`
            : checks.data.length >= limit
              ? `The newest ${limit} signals ${dates.phrase}. Pick fewer days to see the rest.`
              : `${checks.data.length} signal${checks.data.length === 1 ? '' : 's'} ${dates.phrase}.`}
        </p>
      )}
      {!dates.active && checks.isSuccess && checks.data.length === 0 && (
        <p className="text-sm text-slate-400">
          No signals yet. When the AI finds a trade, you will see here whether your rules allowed
          it.
        </p>
      )}
      <ul className="divide-y divide-slate-800/80">
        {checks.data?.slice(0, showAll ? undefined : SIGNALS_SHOWN).map((c) => (
          <CheckRow key={`${c.decisionId}`} check={c} tradeId={tradeOf(c.decisionId)} now={now} />
        ))}
      </ul>
      {!showAll && (checks.data?.length ?? 0) > SIGNALS_SHOWN && (
        <button
          type="button"
          onClick={() => setShowAll(true)}
          className="text-sm text-sky-300 hover:underline"
        >
          Show all {checks.data?.length} signals
        </button>
      )}
    </section>
  )
}

/** One signal: taken, or blocked with the reasons. */
function CheckRow({
  check,
  tradeId,
  now,
}: {
  check: PreTradeCheck
  /** The trade it became; undefined when there is none, or it is not among the newest. */
  tradeId: number | undefined
  now: number
}) {
  return (
    <li className="py-3 text-sm first:pt-0 last:pb-0">
      <div className="flex flex-wrap items-center gap-2">
        <span
          className={`rounded-md px-2 py-0.5 text-xs font-semibold ${
            check.direction === 'SHORT'
              ? 'bg-rose-500/15 text-rose-300'
              : 'bg-emerald-500/15 text-emerald-300'
          }`}
        >
          {check.direction === 'SHORT' ? 'Sell' : 'Buy'}
        </span>
        <Link to={`/insights/${check.decisionId}`} className="font-medium hover:underline">
          {assetName(check.symbol)}
        </Link>
        <ScoreBadge score={check.checklistScore} />
        <span
          className={`rounded-full px-2 py-0.5 text-xs font-semibold ${
            check.taken ? 'bg-emerald-500/15 text-emerald-300' : 'bg-slate-500/20 text-slate-300'
          }`}
        >
          {check.taken
            ? check.mode === 'EXCHANGE'
              ? 'Sent to Delta'
              : 'Taken (practice)'
            : blockLabel(check.vetoes.map((v) => v.code))}
        </span>
        {check.taken && <SetupGradeBadge grade={check.setupGrade} riskPct={check.riskPct} />}
        <span className="ml-auto text-xs text-slate-500">{whenText(check.checkedAt, now)}</span>
      </div>
      <StrategyLine strategy={check.strategy} reason className="mt-1" />
      {!check.taken && (
        <ul className="mt-1 list-disc pl-5 text-slate-400">
          {check.vetoes.map((v) => (
            <li key={v.code}>{v.message}</li>
          ))}
        </ul>
      )}
      {check.taken && (
        <p className="mt-1 text-slate-400">
          Risking {check.riskPct}% of the balance.
          {check.mode === 'EXCHANGE' && (
            <>
              {' '}
              <Link
                to={tradeId === undefined ? '/positions' : tradePath(tradeId)}
                className="text-sky-300 hover:underline"
              >
                See the trade
              </Link>
            </>
          )}
        </p>
      )}
    </li>
  )
}

/** The discipline log, folded. */
function History({ status }: { status: AutopilotStatus }) {
  const now = useNow(30_000)
  if (status.recentEvents.length === 0) {
    return null
  }
  return (
    <details className="surface p-4">
      <summary className="cursor-pointer text-sm font-medium text-slate-300">
        History: stops, breaks and limit changes
      </summary>
      <ul className="mt-3 space-y-1 text-sm">
        {status.recentEvents.map((e) => (
          <li key={`${e.type}-${e.at}`} className="flex gap-3">
            <span className="w-20 shrink-0 text-xs text-slate-500">{formatAge(e.at, now)}</span>
            <span className="text-slate-300">
              {EVENT_LABELS[e.type] ?? e.type}
              {e.detail ? `: ${e.detail}` : ''}
            </span>
          </li>
        ))}
      </ul>
    </details>
  )
}
