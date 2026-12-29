import { useMutation, useQueryClient } from '@tanstack/react-query'
import { retireStrategy, startStrategyNow } from '../api/researchApi'
import type {
  AdoptedStrategy,
  CandidateResult,
  SearchWindow,
  StrategyHealth,
  StrategyLive,
} from '../api/researchTypes'
import { formatClock } from '../lib/discipline'
import { formatNumber } from '../lib/format'
import { beatsLuck } from '../lib/luck'
import {
  candleWord,
  exitRule,
  FAMILY_LABELS,
  HEALTH_CLASS,
  HEALTH_LABELS,
  healthDetail,
  type InUseItem,
} from '../lib/research'
import { ADOPTED_KEY, LIVE_KEY } from '../lib/strategyKeys'
import {
  type FoundStrategy,
  liveLine,
  practiceLine,
  tradesLabel,
  trialNote,
} from '../lib/strategySlots'
import { StrategyDetails } from './StrategyDetails'

/** What a playbook trades in one kind of market. */
function partWords(part: AdoptedStrategy | null): string {
  return part
    ? `${FAMILY_LABELS[part.family]}${part.withTrendOnly ? ', with the trend only' : ''}`
    : 'no trades'
}

/** Props of {@link StrategyInUse}. */
interface StrategyInUseProps {
  item: InUseItem
  /** Its result in the newest search, or null when that search did not list it. */
  tested: FoundStrategy | null
  candidates: CandidateResult[]
  window: SearchWindow | undefined
  /** What a strategy trade risks now, percent of the balance; null while unknown. */
  riskPct: number | null
  /** Its newest daily test, or null before the first. */
  health: StrategyHealth | null
  /** Its real trades and newest look at the market, one row per playbook part. */
  live: StrategyLive[]
}

/**
 * The strategy the autopilot trades on one market: how it is doing, and a way to stop it. A new one
 * is on trial first: it shows its practice trades and can be started early.
 */
export function StrategyInUse({
  item,
  tested,
  candidates,
  window,
  riskPct,
  health,
  live,
}: StrategyInUseProps) {
  const queryClient = useQueryClient()
  const retire = useMutation({
    mutationFn: retireStrategy,
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ADOPTED_KEY }),
  })
  const start = useMutation({
    mutationFn: startStrategyNow,
    onSuccess: () => queryClient.invalidateQueries({ queryKey: LIVE_KEY }),
  })
  const trial = live.find((l) => l.trial != null)?.trial ?? null
  const newest = live.find((l) => l.note != null)
  const kind = item.single ? FAMILY_LABELS[item.single.family] : 'Playbook, switches by market'
  return (
    <section
      aria-label={`${item.name} in use`}
      className={`space-y-2 rounded-xl border p-4 text-sm ${
        trial ? 'border-amber-500/40 bg-amber-500/5' : 'border-emerald-600/40 bg-emerald-600/5'
      }`}
    >
      <div className="flex items-start justify-between gap-3">
        <div>
          <p className={`text-xs ${trial ? 'text-amber-200' : 'text-emerald-300'}`}>
            {trial
              ? trial.extended
                ? 'On trial, longer than planned'
                : `On trial, day ${trial.day} of ${trial.days}`
              : 'In use'}
          </p>
          <h3 className="text-base font-semibold text-slate-100">{item.name}</h3>
          <p className="text-xs text-slate-400">
            {kind} · {candleWord(item.timeframe)} candles
          </p>
        </div>
        <button
          type="button"
          disabled={retire.isPending}
          onClick={() => retire.mutate(item.retireId)}
          className="shrink-0 rounded-md border border-slate-600 px-3 py-1.5 text-sm text-slate-200 hover:border-slate-400"
        >
          Stop using
        </button>
      </div>
      {trial ? (
        <div className="space-y-2">
          <p className="font-medium text-slate-100">Practice: {practiceLine(trial.practice)}</p>
          <p className="text-slate-300">{trialNote(trial)}</p>
          <button
            type="button"
            disabled={start.isPending}
            onClick={() => start.mutate(item.retireId)}
            className="rounded-md border border-amber-500/50 px-3 py-1.5 text-sm text-amber-100 hover:border-amber-300 disabled:opacity-40"
          >
            Start trading now
          </button>
          {start.isError && (
            <p role="alert" className="text-xs text-rose-300">
              Could not start it. Try again.
            </p>
          )}
        </div>
      ) : (
        <p className="font-medium text-slate-100">
          {tradesLabel(live)}: {liveLine(live)}
        </p>
      )}
      <p className="text-slate-400">
        {item.single
          ? exitRule(item.single)
          : `Trending: ${partWords(item.trending)}. Sideways: ${partWords(item.ranging)}.`}
      </p>
      {tested && (
        <p className="text-slate-400">
          In tests: {tested.item.unseen.totalR > 0 ? '+' : ''}
          {formatNumber(tested.item.unseen.totalR, 1)}R over {tested.item.unseen.trades} trades,{' '}
          {formatNumber(tested.item.unseen.winRatePct, 0)}% won.
          {beatsLuck(tested.item) === false && ' That could be luck.'}
        </p>
      )}
      {newest?.checkedAt && (
        <p className="text-xs text-slate-400">
          {formatClock(newest.checkedAt)}: {newest.note}
        </p>
      )}
      {health ? (
        <p className="text-xs text-slate-400">
          <span className={`mr-2 rounded-full px-2 py-0.5 ring-1 ${HEALTH_CLASS[health.status]}`}>
            {HEALTH_LABELS[health.status]}
          </span>
          {healthDetail(health.report.reason)}
        </p>
      ) : (
        <p className="text-xs text-slate-400">First daily test at 07:00.</p>
      )}
      {tested && (
        <StrategyDetails found={tested} candidates={candidates} window={window} riskPct={riskPct} />
      )}
      {retire.isError && (
        <p role="alert" className="text-xs text-rose-300">
          Could not stop it. Try again.
        </p>
      )}
    </section>
  )
}
