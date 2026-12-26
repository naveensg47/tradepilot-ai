import { useMutation, useQueries, useQuery, useQueryClient } from '@tanstack/react-query'
import { useEffect, useRef, useState } from 'react'
import { fetchDisciplineSettings } from '../api/autopilotApi'
import { ApiError } from '../api/http'
import { fetchInstruments } from '../api/marketApi'
import {
  adoptPlaybook,
  adoptStrategy,
  fetchAdopted,
  fetchSearch,
  fetchSearches,
  startSearch,
} from '../api/researchApi'
import type {
  AdoptedStrategy,
  CandidateResult,
  PlaybookResult,
  SearchWindow,
  SliceStats,
  StrategySearch,
  TradingStyle,
} from '../api/researchTypes'
import { RobustnessChecks } from '../components/RobustnessChecks'
import { AdoptReview } from '../components/AdoptReview'
import { StrategySlots } from '../components/StrategySlots'
import { RCurveChart } from '../components/RCurveChart'
import { assetName } from '../lib/decisions'
import { formatClock } from '../lib/discipline'
import { formatNumber } from '../lib/format'
import { STYLES } from '../lib/signals'
import { ADOPTED_KEY, SEARCHES_KEY } from '../lib/strategyKeys'
import { newestSearchFor, type Slot, slotAdvice } from '../lib/strategySlots'
import {
  byMarketLine,
  candleWord,
  checksSummary,
  entryRule,
  exitRule,
  FAMILY_LABELS,
  monthsBetween,
  playbookHeadline,
  playbookVersusSingle,
  signedRValue,
  sliceSentence,
  STYLE_HINTS,
  STYLE_LABELS,
  tradesPerWeek,
  unseenHeadline,
  adoptionFacts,
  orderByOlderMonths,
  VERDICT_CLASS,
  VERDICT_LABELS,
} from '../lib/research'

/** Strategies shown per style before "Show more". */
const SHOWN_PER_STYLE = 3

/** Error text from a failed call: the server's explanation when it gave one. */
function errorText(error: unknown, fallback: string): string {
  if (error instanceof ApiError && error.detail) {
    return error.detail
  }
  return fallback
}

/**
 * Choose strategies (ADR-0030, ADR-0136): the trader's scalp, intraday and swing slots per market,
 * the strategies found for the slot being filled, and the search over one to two years of
 * real-market candles. No AI calls.
 */
export function StrategyFinder() {
  const queryClient = useQueryClient()
  const instruments = useQuery({ queryKey: ['market', 'instruments'], queryFn: fetchInstruments })
  const discipline = useQuery({ queryKey: ['discipline'], queryFn: fetchDisciplineSettings })
  const symbols = instruments.data?.map((i) => i.symbol) ?? []
  const riskRow = discipline.data?.settings.find((r) => r.key === 'RISK_PCT')
  const riskPct = riskRow ? Number(riskRow.value) : 0.5
  const searches = useQuery({ queryKey: SEARCHES_KEY, queryFn: () => fetchSearches(50) })
  const adopted = useQuery({ queryKey: ADOPTED_KEY, queryFn: fetchAdopted })
  const [chosen, setChosen] = useState<Slot | null>(null)
  const picker = useRef<HTMLDivElement>(null)
  useEffect(() => {
    if (chosen) {
      picker.current?.scrollIntoView?.({ behavior: 'smooth', block: 'start' })
    }
  }, [chosen])

  const latest = searches.data?.[0]
  const running = useQuery({
    queryKey: [...SEARCHES_KEY, latest?.id, 'progress'],
    queryFn: () => fetchSearch(latest?.id as number),
    enabled: latest?.status === 'RUNNING',
    refetchInterval: (q) => (q.state.data && q.state.data.status !== 'RUNNING' ? false : 2000),
  })
  const finished = running.data != null && running.data.status !== 'RUNNING'
  useEffect(() => {
    if (finished) {
      void queryClient.invalidateQueries({ queryKey: SEARCHES_KEY, exact: true })
    }
  }, [finished, queryClient])

  // Each slot shows the newest search that covers it, so more than one search may be needed.
  const searchOf = (slot: Slot) => newestSearchFor(searches.data ?? [], slot)
  const ids = [
    ...new Set(
      symbols
        .flatMap((symbol) => STYLES.map((style) => searchOf({ symbol, style })?.id))
        .filter((id): id is number => id != null),
    ),
  ]
  const details = useQueries({
    queries: ids.map((id) => ({
      queryKey: [...SEARCHES_KEY, id],
      queryFn: () => fetchSearch(id),
      staleTime: Infinity,
    })),
  })
  const detailOf = (slot: Slot): StrategySearch | null | undefined => {
    const search = searchOf(slot)
    if (!search) {
      return searches.data ? null : undefined
    }
    return details[ids.indexOf(search.id)]?.data
  }
  const failed = searches.isError || details.some((d) => d.isError)
  const open = chosen ? detailOf(chosen) : null
  const busy = latest?.status === 'RUNNING' && !finished

  return (
    <div className="space-y-6">
      {(searches.isPending || instruments.isPending) && <p className="text-slate-400">Loading…</p>}
      {(failed || instruments.isError || adopted.isError) && (
        <p role="alert" className="text-sm text-rose-300">
          Could not load all of your strategies. Reload the page to try again.
        </p>
      )}
      {symbols.length > 0 && adopted.data && (
        <StrategySlots
          symbols={symbols}
          adopted={adopted.data}
          resultOf={(slot) => {
            const detail = detailOf(slot)
            return detail === undefined ? undefined : (detail?.result ?? null)
          }}
          chosen={chosen}
          onChoose={setChosen}
        />
      )}
      <div ref={picker} className="scroll-mt-20">
        {chosen && open && (
          <SlotPicker
            key={`${chosen.symbol}-${chosen.style}`}
            slot={chosen}
            search={open}
            adopted={adopted.data ?? []}
            riskPct={riskPct}
            onClose={() => setChosen(null)}
          />
        )}
      </div>
      {busy && (
        <div role="status" className="rounded-xl border border-sky-500/30 bg-sky-500/5 p-4">
          <p className="text-sm font-medium text-sky-200">Searching…</p>
          <p className="mt-1 text-sm text-slate-300">{running.data?.progress ?? 'Starting'}</p>
        </div>
      )}
      {latest?.status === 'FAILED' && (
        <p role="alert" className="rounded-xl border border-rose-500/30 p-4 text-sm text-rose-300">
          The last search stopped: {latest.error ?? 'unknown error'}
        </p>
      )}
      {symbols.length > 0 && searches.data && (
        <section aria-label="Search for strategies" className="space-y-2">
          <h2 className="text-lg font-semibold">Search for new strategies</h2>
          <p className="text-sm text-slate-400">
            {latest
              ? `Last search: ${formatClock(latest.startedAt)}.`
              : 'No searches yet. The first one downloads up to two years of prices, so it takes a few minutes.'}
          </p>
          <SearchForm
            symbols={symbols}
            disabled={busy}
            onStarted={() => {
              void queryClient.invalidateQueries({ queryKey: SEARCHES_KEY, exact: true })
            }}
          />
        </section>
      )}
    </div>
  )
}

/** Years, instruments and styles, and the start button. */
function SearchForm({
  symbols,
  disabled,
  onStarted,
}: {
  symbols: string[]
  disabled: boolean
  onStarted: (s: StrategySearch) => void
}) {
  const [years, setYears] = useState(2)
  const [picked, setPicked] = useState<string[]>(symbols)
  const [styles, setStyles] = useState<TradingStyle[]>([...STYLES])
  const start = useMutation({
    mutationFn: () => startSearch({ symbols: picked, years, styles }),
    onSuccess: onStarted,
  })
  const toggle = <T,>(list: T[], value: T): T[] =>
    list.includes(value) ? list.filter((v) => v !== value) : [...list, value]
  const chip = (on: boolean) =>
    `cursor-pointer rounded-full border px-3 py-1 text-sm ${
      on ? 'border-sky-500/60 bg-sky-500/15 text-sky-200' : 'border-slate-700 text-slate-400'
    }`

  return (
    <form
      aria-label="Find strategies"
      onSubmit={(e) => {
        e.preventDefault()
        start.mutate()
      }}
      className="space-y-4 surface p-4"
    >
      <div className="flex flex-wrap items-center gap-6">
        <fieldset className="flex items-center gap-2">
          <legend className="sr-only">History</legend>
          <span className="text-sm text-slate-300">History</span>
          {[1, 2].map((y) => (
            <button
              key={y}
              type="button"
              aria-pressed={years === y}
              onClick={() => setYears(y)}
              className={chip(years === y)}
            >
              {y} {y === 1 ? 'year' : 'years'}
            </button>
          ))}
        </fieldset>
        <fieldset className="flex items-center gap-2">
          <legend className="sr-only">Instruments</legend>
          <span className="text-sm text-slate-300">Instruments</span>
          {symbols.map((s) => (
            <button
              key={s}
              type="button"
              aria-pressed={picked.includes(s)}
              onClick={() => setPicked(toggle(picked, s))}
              className={chip(picked.includes(s))}
            >
              {assetName(s)}
            </button>
          ))}
        </fieldset>
        <fieldset className="flex items-center gap-2">
          <legend className="sr-only">Styles</legend>
          <span className="text-sm text-slate-300">Styles</span>
          {STYLES.map((s) => (
            <button
              key={s}
              type="button"
              title={STYLE_HINTS[s]}
              aria-pressed={styles.includes(s)}
              onClick={() => setStyles(toggle(styles, s))}
              className={chip(styles.includes(s))}
            >
              {STYLE_LABELS[s]}
            </button>
          ))}
        </fieldset>
      </div>
      <div className="flex flex-wrap items-center gap-3">
        <button
          type="submit"
          disabled={disabled || start.isPending || picked.length === 0 || styles.length === 0}
          className="rounded-md bg-sky-600 px-4 py-2 text-sm font-semibold text-white hover:bg-sky-500 disabled:opacity-50"
        >
          {disabled ? 'Searching…' : 'Find strategies'}
        </button>
        <p className="text-xs text-slate-400">
          Tries hundreds of rule sets. Picks the best on the older 70% of the history, then checks
          them on the newest 30% they never saw. No AI, no cost.
        </p>
        {start.error && (
          <p role="alert" className="text-sm text-rose-300">
            {errorText(start.error, 'The search could not start.')}
          </p>
        )}
      </div>
    </form>
  )
}

/** The strategies found for one slot, best first, each with a review before it is used. */
function SlotPicker({
  slot,
  search,
  adopted,
  riskPct,
  onClose,
}: {
  slot: Slot
  search: StrategySearch
  adopted: AdoptedStrategy[]
  riskPct: number
  onClose: () => void
}) {
  const [all, setAll] = useState(false)
  const result = search.result
  if (!result) {
    return null
  }
  const mine = (c: Slot) => c.symbol === slot.symbol && c.style === slot.style
  const window = result.windows.find((w) => w.symbol === slot.symbol)
  const items = orderByOlderMonths(result.candidates.filter(mine))
  const playbooks = orderByOlderMonths((result.playbooks ?? []).filter(mine))
  const usable = [...items, ...playbooks].some((c) => c.verdict !== 'FAILED')
  const shown = all ? items : items.slice(0, SHOWN_PER_STYLE)
  const title = `${STYLE_LABELS[slot.style]} strategies for ${assetName(slot.symbol)}`
  return (
    <section aria-label={title} className="space-y-3">
      <div className="flex flex-wrap items-start justify-between gap-3">
        <h2 className="text-lg font-semibold">{title}</h2>
        <button type="button" onClick={onClose} className="text-sm text-sky-300 hover:underline">
          Close list
        </button>
      </div>
      {!usable && (
        <p
          role="note"
          className="rounded-md border border-amber-500/30 bg-amber-500/10 p-3 text-sm text-amber-100"
        >
          {slotAdvice(result, slot).text} The AI still looks for{' '}
          {STYLE_LABELS[slot.style].toLowerCase()} trades itself.
        </p>
      )}
      <p className="text-sm text-slate-400">
        Search of {formatClock(search.startedAt)}.{' '}
        {window &&
          `Chosen on ${monthsBetween(window.from, window.split)} months, checked on the next ${monthsBetween(window.split, window.to)}. `}
        Strategies are ordered by the older months only; the never-seen months decide just pass or
        fail and never move one up the list.
      </p>
      {playbooks.length > 0 && (
        <ul aria-label={`${STYLE_LABELS[slot.style]} playbooks`} className="space-y-3">
          {playbooks.map((p) => (
            <PlaybookCard
              key={p.id}
              p={p}
              candidates={result.candidates}
              searchId={search.id}
              window={window}
              inUse={adopted.some((a) => mine(a) && a.playbookId === p.id)}
              riskPct={riskPct}
            />
          ))}
        </ul>
      )}
      <ul className="space-y-3">
        {shown.map((c) => (
          <CandidateCard
            key={c.id}
            c={c}
            searchId={search.id}
            window={window}
            inUse={adopted.some((a) => mine(a) && !a.playbookId && a.candidateId === c.id)}
            riskPct={riskPct}
          />
        ))}
      </ul>
      {items.length > SHOWN_PER_STYLE && (
        <button
          type="button"
          onClick={() => setAll(!all)}
          className="text-sm text-sky-300 hover:underline"
        >
          {all ? 'Show fewer' : `Show ${items.length - SHOWN_PER_STYLE} more`}
        </button>
      )}
    </section>
  )
}

/**
 * A regime playbook (ADR-0032): which strategy trades in trending and sideways markets, what they
 * did together on the unseen months, how that compares with the best single strategy, and adopt.
 */
function PlaybookCard({
  p,
  candidates,
  searchId,
  window,
  inUse,
  riskPct,
}: {
  p: PlaybookResult
  candidates: CandidateResult[]
  searchId: number
  window: SearchWindow | undefined
  inUse: boolean
  riskPct: number
}) {
  const queryClient = useQueryClient()
  const adopt = useMutation({
    mutationFn: () => adoptPlaybook(searchId, p.id),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ADOPTED_KEY }),
  })
  const versus = playbookVersusSingle(p, candidates)
  return (
    <li className="rounded-xl border border-sky-500/40 bg-sky-500/5 p-4">
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div className="min-w-0 space-y-1">
          <div className="flex flex-wrap items-center gap-2">
            <span className="font-medium text-slate-100">
              Playbook: switch by market · {candleWord(p.timeframe)} candles
            </span>
            <span className={`rounded-full px-2 py-0.5 text-xs ring-1 ${VERDICT_CLASS[p.verdict]}`}>
              {VERDICT_LABELS[p.verdict]}
            </span>
            {inUse && (
              <span className="rounded-full bg-emerald-600 px-2 py-0.5 text-xs text-white">
                In use
              </span>
            )}
          </div>
          <p
            className={`text-sm font-semibold ${
              p.unseen.totalR > 0 ? 'text-emerald-300' : 'text-rose-300'
            }`}
          >
            {playbookHeadline(p, window)}
          </p>
          {checksSummary(p.robustness) && (
            <p className="text-xs text-slate-400">{checksSummary(p.robustness)}</p>
          )}
          {versus && <p className="text-sm text-slate-300">{versus}</p>}
          <dl className="mt-2 grid gap-1 text-sm sm:grid-cols-[7rem_1fr]">
            <PlaybookSlot label="Trending" part={p.trending} />
            <PlaybookSlot label="Sideways" part={p.ranging} />
            <dt className="text-slate-400">Choppy</dt>
            <dd className="text-slate-400">Stand aside, always.</dd>
          </dl>
        </div>
        <AdoptReview
          label="Adopt playbook"
          blockedReason={
            p.verdict === 'FAILED'
              ? 'It lost money on the months it never saw, so it cannot be adopted.'
              : null
          }
          inUse={inUse}
          facts={adoptionFacts(p, window)}
          target={STYLE_LABELS[p.style] + ' on ' + assetName(p.symbol)}
          pending={adopt.isPending}
          error={adopt.error ? errorText(adopt.error, 'Could not adopt it.') : null}
          onConfirm={() => adopt.mutate()}
        />
      </div>
      <details className="mt-3 rounded-lg border border-slate-800 p-3">
        <summary className="cursor-pointer text-sm text-slate-300">Details for learning</summary>
        <div className="mt-3 space-y-3 text-sm">
          {window && <RCurveChart points={p.curve} split={window.split} />}
          <table className="w-full text-left text-xs text-slate-300">
            <thead className="text-slate-500">
              <tr>
                <th className="py-1 font-normal">Months</th>
                <th className="font-normal">Trades</th>
                <th className="font-normal">Won</th>
                <th className="font-normal">Per trade</th>
                <th className="font-normal">Total</th>
                <th className="font-normal">Worst dip</th>
              </tr>
            </thead>
            <tbody>
              <StatsRow label="Chosen on (older)" s={p.training} />
              <StatsRow label="Never seen (newer)" s={p.unseen} />
              <StatsRow label="Last 90 days" s={p.recent} />
            </tbody>
          </table>
          <p className="text-xs text-slate-400">
            Both strategies were replayed together on one account, one trade at a time, with your
            daily limits. Never-seen months: {sliceSentence(p.unseen, riskPct)} Profitable in{' '}
            {p.profitableQuarters} of {p.quarters} quarters. The market kind comes from the same
            rules the autopilot uses live.
          </p>
          {p.robustness && <RobustnessChecks report={p.robustness} />}
        </div>
      </details>
    </li>
  )
}

/** One market kind of a playbook: its strategy in words, or "stand aside". */
function PlaybookSlot({ label, part }: { label: string; part: CandidateResult | null }) {
  return (
    <>
      <dt className="text-slate-400">{label}</dt>
      <dd className="text-slate-300">
        {part ? (
          <>
            <span className="font-medium text-slate-100">{FAMILY_LABELS[part.family]}</span>
            {part.withTrendOnly ? ' (only with the trend)' : ''}. {entryRule(part)}{' '}
            <span className="text-slate-400">{exitRule(part)}</span>
          </>
        ) : (
          <span className="text-slate-400">Stand aside: nothing worked well enough here.</span>
        )}
      </dd>
    </>
  )
}

/** One strategy: verdict, rules in words, unseen-months result, adopt, details. */
function CandidateCard({
  c,
  searchId,
  window,
  inUse,
  riskPct,
}: {
  c: CandidateResult
  searchId: number
  window: SearchWindow | undefined
  inUse: boolean
  riskPct: number
}) {
  const queryClient = useQueryClient()
  const adopt = useMutation({
    mutationFn: () => adoptStrategy(searchId, c.id),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ADOPTED_KEY }),
  })
  return (
    <li className="surface p-4">
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div className="min-w-0 space-y-1">
          <div className="flex flex-wrap items-center gap-2">
            <span className="font-medium text-slate-100">{FAMILY_LABELS[c.family]}</span>
            <span className={`rounded-full px-2 py-0.5 text-xs ring-1 ${VERDICT_CLASS[c.verdict]}`}>
              {VERDICT_LABELS[c.verdict]}
            </span>
            {inUse && (
              <span className="rounded-full bg-emerald-600 px-2 py-0.5 text-xs text-white">
                In use
              </span>
            )}
          </div>
          <p
            className={`text-sm font-semibold ${
              c.unseen.totalR > 0 ? 'text-emerald-300' : 'text-rose-300'
            }`}
          >
            {unseenHeadline(c, window)}
          </p>
          {checksSummary(c.robustness) && (
            <p className="text-xs text-slate-400">{checksSummary(c.robustness)}</p>
          )}
          <p className="text-sm text-slate-300">{entryRule(c)}</p>
          <p className="text-sm text-slate-400">{exitRule(c)}</p>
        </div>
        <AdoptReview
          label="Adopt"
          blockedReason={
            c.verdict === 'FAILED'
              ? 'It lost money on the months it never saw, so it cannot be adopted.'
              : null
          }
          inUse={inUse}
          facts={adoptionFacts(c, window)}
          target={STYLE_LABELS[c.style] + ' on ' + assetName(c.symbol)}
          pending={adopt.isPending}
          error={adopt.error ? errorText(adopt.error, 'Could not adopt it.') : null}
          onConfirm={() => adopt.mutate()}
        />
      </div>
      <details className="mt-3 rounded-lg border border-slate-800 p-3">
        <summary className="cursor-pointer text-sm text-slate-300">Details for learning</summary>
        <div className="mt-3 space-y-3 text-sm">
          {window && <RCurveChart points={c.curve} split={window.split} />}
          <table className="w-full text-left text-xs text-slate-300">
            <thead className="text-slate-500">
              <tr>
                <th className="py-1 font-normal">Months</th>
                <th className="font-normal">Trades</th>
                <th className="font-normal">Won</th>
                <th className="font-normal">Per trade</th>
                <th className="font-normal">Total</th>
                <th className="font-normal">Worst dip</th>
              </tr>
            </thead>
            <tbody>
              <StatsRow label="Chosen on (older)" s={c.training} />
              <StatsRow label="Never seen (newer)" s={c.unseen} />
              <StatsRow label="Last 90 days" s={c.recent} />
            </tbody>
          </table>
          <p className="text-xs text-slate-400">
            Never-seen months: {sliceSentence(c.unseen, riskPct)} Profitable in{' '}
            {c.profitableQuarters} of {c.quarters} quarters.
            {window
              ? ` About ${tradesPerWeek(c.unseen.trades, window.split, window.to)} trades a week.`
              : ''}{' '}
            R is the amount risked on one trade; +1R means a win as large as the risk.
          </p>
          {byMarketLine(c.byRegime) && (
            <p className="text-xs text-slate-400">
              By kind of market, over the whole history: {byMarketLine(c.byRegime)}. It never trades
              when the market is choppy.
            </p>
          )}
          {c.robustness && <RobustnessChecks report={c.robustness} />}
        </div>
      </details>
    </li>
  )
}

/** One row of the details table. */
function StatsRow({ label, s }: { label: string; s: SliceStats }) {
  return (
    <tr className="border-t border-slate-800">
      <td className="py-1">{label}</td>
      <td>{s.trades}</td>
      <td>{s.trades ? `${formatNumber(s.winRatePct, 0)}%` : '-'}</td>
      <td>{s.trades ? signedRValue(s.avgR) : '-'}</td>
      <td className={s.totalR >= 0 ? 'text-emerald-300' : 'text-rose-300'}>
        {s.trades ? signedRValue(s.totalR) : '-'}
      </td>
      <td>{s.trades ? `-${formatNumber(s.maxDrawdownR, 1)}R` : '-'}</td>
    </tr>
  )
}
