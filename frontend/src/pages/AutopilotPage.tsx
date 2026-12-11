import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Link } from 'react-router'
import { fetchPreTradeChecks, requestResume } from '../api/autopilotApi'
import type { AutopilotStatus, PreTradeCheck } from '../api/autopilotTypes'
import { TradingModeCard } from '../components/TradingModeCard'
import { MorningReportCard } from '../components/MorningReportCard'
import { ScorecardCard } from '../components/ScorecardCard'
import { WhyNoTradesCard } from '../components/WhyNoTradesCard'
import { ApiError } from '../api/http'
import { ScoreBadge } from '../components/ScoreBadge'
import { useAutopilotStatus } from '../hooks/useAutopilotStatus'
import { useNow } from '../hooks/useNow'
import { assetName, formatUsd } from '../lib/decisions'
import {
  EVENT_LABELS,
  formatClock,
  lossToday,
  meterFraction,
  STATE_LABELS,
  stateTone,
  TONE_CLASS,
} from '../lib/discipline'
import { formatAge, formatDelay } from '../lib/format'
import { formatSignedUsd } from '../lib/money'

/**
 * Autopilot (/autopilot): is the autopilot allowed to trade right now, and if not, why and until
 * when; every call it made and how it turned out (ADR-0036); where allowed trades go (practice or the Delta testnet, Phase 2c); today's limits as
 * meters; why it has been quiet; whether prices are on time; and every signal with "taken" or "blocked, because…".
 */
export function AutopilotPage() {
  const status = useAutopilotStatus()
  return (
    <div className="space-y-5">
      <h1 className="text-2xl font-bold">Autopilot</h1>
      {status.isPending && <p className="text-slate-400">Loading…</p>}
      {status.error && <p className="text-rose-300">Could not load the autopilot status.</p>}
      {status.data && (
        // Top row: can it trade, and how much room is left today (ADR-0040 layout).
        <div className="grid gap-4 xl:grid-cols-[minmax(0,2fr)_minmax(0,3fr)]">
          <div className="space-y-2">
            <StatusCard status={status.data} />
            <PricesLine status={status.data} />
          </div>
          <TodayMeters status={status.data} />
        </div>
      )}
      <MorningReportCard />
      <ScorecardCard />
      <div className="grid items-start gap-4 xl:grid-cols-2">
        <DecisionFeed />
        {status.data && (
          <div className="space-y-4">
            <TradingModeCard />
            <WhyNoTradesCard />
          </div>
        )}
      </div>
      {status.data && <History status={status.data} />}
    </div>
  )
}

/** The big answer: can it trade, why not, until when. */
function StatusCard({ status }: { status: AutopilotStatus }) {
  const now = useNow(30_000)
  const queryClient = useQueryClient()
  const resume = useMutation({
    mutationFn: requestResume,
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ['autopilot'] }),
  })
  const tone = stateTone(status.state)
  return (
    <section aria-label="Status" className={`space-y-2 rounded-xl border p-5 ${TONE_CLASS[tone]}`}>
      <p className="text-xl font-semibold">{STATE_LABELS[status.state]}</p>
      {status.reasons.length > 0 && (
        <ul className="space-y-1 text-sm">
          {status.reasons.map((r) => (
            <li key={r}>{r}</li>
          ))}
        </ul>
      )}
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
      <p className="text-xs opacity-70">
        {status.mode === 'EXCHANGE'
          ? 'Allowed trades go to the Delta testnet with their stop-loss and take-profit.'
          : 'Practice: every signal is checked against your rules, but no orders are sent.'}
      </p>
    </section>
  )
}

/** Today's limits as meters. */
function TodayMeters({ status }: { status: AutopilotStatus }) {
  const m = status.meters
  const loss = lossToday(m.pnlToday)
  return (
    <section aria-label="Today" className="grid gap-3 sm:grid-cols-2">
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
    </section>
  )
}

/** One meter card with a bar that turns amber then red as the limit gets close. */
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
  const colour = fraction >= 1 ? 'bg-rose-500' : fraction >= 0.5 ? 'bg-amber-400' : 'bg-emerald-500'
  return (
    <div className="space-y-2 rounded-xl border border-slate-800 bg-slate-900/60 p-3">
      <p className="text-xs text-slate-400">{label}</p>
      <p className="text-base font-semibold text-slate-100 tabular-nums">{value}</p>
      <div
        role="meter"
        aria-label={label}
        aria-valuemin={0}
        aria-valuemax={100}
        aria-valuenow={Math.round(fraction * 100)}
        className="h-1.5 rounded-full bg-slate-800"
      >
        <div className={`h-1.5 rounded-full ${colour}`} style={{ width: `${fraction * 100}%` }} />
      </div>
      {hint && <p className="text-xs text-emerald-300">{hint}</p>}
    </div>
  )
}

/** Whether prices are on time (latency watchdog). */
function PricesLine({ status }: { status: AutopilotStatus }) {
  const l = status.latency
  return (
    <p className="px-1 text-sm text-slate-300">
      Prices:{' '}
      {l.state === 'HEALTHY' ? (
        <span className="text-emerald-300">on time ({formatDelay(l.p95Ms)} delay)</span>
      ) : (
        <span className="text-amber-200">{l.reason ?? 'late'}</span>
      )}
    </p>
  )
}

/** Every signal and whether the rules let it through. */
function DecisionFeed() {
  const now = useNow(30_000)
  const checks = useQuery({
    queryKey: ['autopilot', 'checks'],
    queryFn: () => fetchPreTradeChecks(50),
    refetchInterval: 30_000,
  })
  return (
    <section aria-label="Signals" className="space-y-2">
      <h2 className="text-lg font-semibold">Signals and what the rules said</h2>
      {checks.isSuccess && checks.data.length === 0 && (
        <p className="text-sm text-slate-400">
          No signals yet. When the AI finds a trade, you will see here whether your rules allowed
          it.
        </p>
      )}
      <ul className="space-y-2">
        {checks.data?.map((c) => (
          <CheckRow key={`${c.decisionId}`} check={c} now={now} />
        ))}
      </ul>
    </section>
  )
}

/** One signal: taken, or blocked with the reasons. */
function CheckRow({ check, now }: { check: PreTradeCheck; now: number }) {
  return (
    <li className="rounded-xl border border-slate-800 bg-slate-900/60 p-3 text-sm">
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
            : 'Blocked'}
        </span>
        <span className="ml-auto text-xs text-slate-500">{formatAge(check.checkedAt, now)}</span>
      </div>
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
              <Link to="/positions" className="text-sky-300 hover:underline">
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
    <details className="rounded-lg border border-slate-800 bg-slate-950/40 p-3">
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
