import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useEffect, useState } from 'react'
import { fetchDisciplineSettings } from '../api/autopilotApi'
import { ApiError } from '../api/http'
import { fetchInstruments } from '../api/marketApi'
import {
  adoptPlaybook,
  adoptStrategy,
  checkStrategyHealthNow,
  fetchAdopted,
  fetchSearch,
  fetchSearches,
  fetchStrategyHealth,
  retireStrategy,
  startSearch,
} from '../api/researchApi'
import type {
  AdoptedStrategy,
  CandidateResult,
  PlaybookResult,
  SearchWindow,
  SliceStats,
  StrategyHealth,
  StrategySearch,
  TradingStyle,
} from '../api/researchTypes'
import { RobustnessChecks } from '../components/RobustnessChecks'
import { RCurveChart } from '../components/RCurveChart'
import { assetName } from '../lib/decisions'
import { formatClock } from '../lib/discipline'
import { formatNumber } from '../lib/format'
import { STYLES } from '../lib/signals'
import {
  byMarketLine,
  candleWord,
  checksSummary,
  HEALTH_CLASS,
  HEALTH_LABELS,
  healthOf,
  entryRule,
  exitRule,
  FAMILY_LABELS,
  groupCandidates,
  groupInUse,
  type InUseItem,
  monthsBetween,
  playbookHeadline,
  playbookVersusSingle,
  signedRValue,
  sliceSentence,
  STYLE_HINTS,
  STYLE_LABELS,
  tradesPerWeek,
  unseenHeadline,
  VERDICT_CLASS,
  VERDICT_LABELS,
} from '../lib/research'

const SEARCHES_KEY = ['strategy-searches'] as const
const ADOPTED_KEY = ['adopted-strategies'] as const
const HEALTH_KEY = ['strategy-health'] as const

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
 * Find strategies (Phase 3c, ADR-0030): search one to two years of real-market candles for
 * strategies that suit each trading style, chosen on the older months and checked on the newest
 * months they never saw, then adopt one per instrument and style. No AI calls.
 */
export function StrategyFinder() {
  const queryClient = useQueryClient()
  const instruments = useQuery({ queryKey: ['market', 'instruments'], queryFn: fetchInstruments })
  const discipline = useQuery({ queryKey: ['discipline'], queryFn: fetchDisciplineSettings })
  const symbols = instruments.data?.map((i) => i.symbol) ?? []
  const riskRow = discipline.data?.settings.find((r) => r.key === 'RISK_PCT')
  const riskPct = riskRow ? Number(riskRow.value) : 0.5
  const searches = useQuery({ queryKey: SEARCHES_KEY, queryFn: () => fetchSearches(10) })
  const adopted = useQuery({ queryKey: ADOPTED_KEY, queryFn: fetchAdopted })
  const [chosenId, setChosenId] = useState<number | null>(null)
  const latest = searches.data?.[0]
  const openId = chosenId ?? latest?.id ?? null
  const open = useQuery({
    queryKey: [...SEARCHES_KEY, openId],
    queryFn: () => fetchSearch(openId as number),
    enabled: openId != null,
    refetchInterval: (q) => (q.state.data?.status === 'RUNNING' ? 2000 : false),
  })
  const running = open.data?.status === 'RUNNING' || latest?.status === 'RUNNING'

  const refresh = () => {
    void queryClient.invalidateQueries({ queryKey: SEARCHES_KEY, exact: true })
  }

  return (
    <div className="space-y-6">
      {symbols.length > 0 && (
        <SearchForm
          symbols={symbols}
          disabled={running}
          onStarted={(s) => {
            setChosenId(s.id)
            refresh()
          }}
        />
      )}
      <InUse adopted={adopted.data ?? []} />
      {searches.data && searches.data.length > 1 && (
        <label className="block text-sm text-slate-300">
          Search
          <select
            value={openId ?? ''}
            onChange={(e) => setChosenId(Number(e.target.value))}
            className="ml-2 rounded-md border border-slate-700 bg-slate-900 px-2 py-1"
          >
            {searches.data.map((s) => (
              <option key={s.id} value={s.id}>
                {formatClock(s.startedAt)} · {s.status === 'DONE' ? 'done' : s.status.toLowerCase()}
              </option>
            ))}
          </select>
        </label>
      )}
      {searches.isPending && <p className="text-slate-400">Loading…</p>}
      {searches.data?.length === 0 && (
        <p className="text-slate-400">
          No searches yet. The first one downloads up to two years of prices, so it takes a few
          minutes; later ones only add the newest candles.
        </p>
      )}
      {open.data && (
        <SearchView
          search={open.data}
          adopted={adopted.data ?? []}
          riskPct={riskPct}
          onFinished={refresh}
        />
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
      className="space-y-4 rounded-xl border border-slate-800 bg-slate-900/60 p-4"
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

/** The strategies and playbooks in use, with "Stop using". */
function InUse({ adopted }: { adopted: AdoptedStrategy[] }) {
  const queryClient = useQueryClient()
  const retire = useMutation({
    mutationFn: retireStrategy,
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ADOPTED_KEY }),
  })
  const health = useQuery({ queryKey: HEALTH_KEY, queryFn: fetchStrategyHealth })
  const checkNow = useMutation({
    mutationFn: checkStrategyHealthNow,
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: HEALTH_KEY })
      void queryClient.invalidateQueries({ queryKey: ADOPTED_KEY })
      void queryClient.invalidateQueries({ queryKey: SEARCHES_KEY })
    },
  })
  const items = groupInUse(adopted)
  const actions = health.data?.actions ?? []
  if (items.length === 0 && actions.length === 0) {
    return null
  }
  return (
    <section aria-label="Strategies in use" className="space-y-2">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <h2 className="text-lg font-semibold">In use</h2>
        {items.length > 0 && (
          <button
            type="button"
            disabled={checkNow.isPending}
            onClick={() => checkNow.mutate()}
            className="rounded-md border border-slate-600 px-2 py-1 text-xs text-slate-300 hover:border-slate-400 disabled:opacity-50"
          >
            {checkNow.isPending ? 'Checking…' : 'Check now'}
          </button>
        )}
      </div>
      <p className="text-sm text-slate-600">
        The autopilot trades these as tested: their candle size, entry rule, stop and target. A
        playbook switches strategy with the market. The AI still has to agree before each trade.
        Every morning at 07:00 each one is replayed on the last 90 days
        {health.data?.autoAdapt === false
          ? '; when one stops working you get a suggestion.'
          : '; one that stops working is replaced by a better one, or stopped.'}
      </p>
      {checkNow.error && (
        <p role="alert" className="text-xs text-rose-300">
          {errorText(checkNow.error, 'Could not check them now.')}
        </p>
      )}
      <ul className="grid gap-2 md:grid-cols-2">
        {items.map((item) => (
          <li
            key={item.key}
            className="flex items-start justify-between gap-3 rounded-lg border border-emerald-500/30 bg-emerald-500/5 p-3"
          >
            <div className="space-y-0.5">
              <p className="text-sm font-medium text-slate-100">
                {assetName(item.symbol)} · {STYLE_LABELS[item.style]} ·{' '}
                {item.single ? FAMILY_LABELS[item.single.family] : 'Playbook'}
              </p>
              {item.single ? (
                <p className="text-xs text-slate-400">{exitRule(item.single)}</p>
              ) : (
                <PlaybookParts item={item} />
              )}
              <p className="text-xs text-slate-500">Adopted {formatClock(item.adoptedAt)}</p>
              <HealthLine health={healthOf(item, health.data?.latest ?? [])} />
            </div>
            <button
              type="button"
              onClick={() => retire.mutate(item.retireId)}
              className="shrink-0 rounded-md border border-slate-600 px-2 py-1 text-xs text-slate-300 hover:border-slate-400"
            >
              Stop using
            </button>
          </li>
        ))}
      </ul>
      {actions.length > 0 && <HealthActions actions={actions} />}
    </section>
  )
}

/** The newest health check of a strategy in use: a badge and its reason. */
function HealthLine({ health }: { health: StrategyHealth | null }) {
  if (!health) {
    return <p className="text-xs text-slate-500">Not checked yet: the first check runs at 07:00.</p>
  }
  return (
    <div className="space-y-0.5 pt-1">
      <span className={`rounded-full px-2 py-0.5 text-xs ring-1 ${HEALTH_CLASS[health.status]}`}>
        {HEALTH_LABELS[health.status]}
      </span>
      <p className="text-xs text-slate-400">
        {health.report.reason} Checked {formatClock(health.checkedAt)}.
      </p>
    </div>
  )
}

/** What the daily checks did lately: replacements, stops and suggestions. */
function HealthActions({ actions }: { actions: StrategyHealth[] }) {
  const word = { REPLACED: 'Replaced', RETIRED: 'Stopped', SUGGESTED: 'Suggestion', NONE: '' }
  return (
    <details className="rounded-lg border border-slate-800 p-3">
      <summary className="cursor-pointer text-sm text-slate-300">
        What the daily check changed ({actions.length})
      </summary>
      <ul className="mt-2 space-y-2 text-xs">
        {actions.map((a) => (
          <li key={a.id} className="space-y-0.5">
            <p className="text-slate-200">
              <span className="font-medium">{word[a.action]}</span> · {assetName(a.symbol)} ·{' '}
              {STYLE_LABELS[a.style]} · {formatClock(a.checkedAt)}
            </p>
            <p className="text-slate-400">
              {a.report.description}. {a.report.reason} {a.report.outcome ?? ''}
            </p>
          </li>
        ))}
      </ul>
    </details>
  )
}

/** A playbook in use: which strategy trades in which market. */
function PlaybookParts({ item }: { item: InUseItem }) {
  const part = (a: AdoptedStrategy | null) =>
    a
      ? `${FAMILY_LABELS[a.family]}${a.withTrendOnly ? ', with the trend only' : ''}`
      : 'stand aside'
  return (
    <p className="text-xs text-slate-400">
      {candleWord(item.timeframe)} candles. Trending: {part(item.trending)}. Sideways:{' '}
      {part(item.ranging)}. Choppy: stand aside.
    </p>
  )
}

/** One search: progress while running, then results by instrument and style. */
function SearchView({
  search,
  adopted,
  riskPct,
  onFinished,
}: {
  search: StrategySearch
  adopted: AdoptedStrategy[]
  riskPct: number
  onFinished: () => void
}) {
  const finished = search.status !== 'RUNNING'
  useEffect(() => {
    if (finished) {
      onFinished()
    }
  }, [finished, onFinished])
  if (search.status === 'RUNNING') {
    return (
      <div role="status" className="rounded-xl border border-sky-500/30 bg-sky-500/5 p-4">
        <p className="text-sm font-medium text-sky-200">Searching…</p>
        <p className="mt-1 text-sm text-slate-300">{search.progress ?? 'Starting'}</p>
      </div>
    )
  }
  if (search.status === 'FAILED') {
    return (
      <p role="alert" className="rounded-xl border border-rose-500/30 p-4 text-sm text-rose-300">
        The search stopped: {search.error ?? 'unknown error'}
      </p>
    )
  }
  const result = search.result
  if (!result) {
    return null
  }
  const groups = groupCandidates(result.candidates)
  return (
    <div className="space-y-8">
      <p className="text-sm text-slate-400">
        Tried {formatNumber(result.tested, 0)} rule sets in{' '}
        {formatNumber(result.durationMs / 1000, 0)} seconds.{' '}
        {result.windows
          .map(
            (w) =>
              `${assetName(w.symbol)}: chosen on ${monthsBetween(w.from, w.split)} months, ` +
              `checked on the next ${monthsBetween(w.split, w.to)}.`,
          )
          .join(' ')}
      </p>
      {groups.length === 0 && (
        <p className="text-slate-300">
          Nothing made money on the older months after fees, so there is nothing to check. Try
          another style or more history.
        </p>
      )}
      {groups.map((g) => (
        <section key={g.symbol} aria-label={assetName(g.symbol)} className="space-y-4">
          <h2 className="text-xl font-semibold">{assetName(g.symbol)}</h2>
          {g.styles.map((s) => (
            <StyleGroup
              key={s.style}
              style={s.style}
              items={s.items}
              playbooks={(result.playbooks ?? []).filter(
                (p) => p.symbol === g.symbol && p.style === s.style,
              )}
              candidates={result.candidates}
              searchId={search.id}
              window={result.windows.find((w) => w.symbol === g.symbol)}
              adopted={adopted}
              riskPct={riskPct}
            />
          ))}
        </section>
      ))}
    </div>
  )
}

/** The strategies of one style, best first. */
function StyleGroup({
  style,
  items,
  playbooks,
  candidates,
  searchId,
  window,
  adopted,
  riskPct,
}: {
  style: TradingStyle
  items: CandidateResult[]
  playbooks: PlaybookResult[]
  candidates: CandidateResult[]
  searchId: number
  window: SearchWindow | undefined
  adopted: AdoptedStrategy[]
  riskPct: number
}) {
  const [all, setAll] = useState(false)
  const held = items.filter((c) => c.verdict !== 'FAILED').length
  const shown = all ? items : items.slice(0, SHOWN_PER_STYLE)
  return (
    <div className="space-y-2">
      <h3 className="text-base font-semibold text-slate-200">
        {STYLE_LABELS[style]}{' '}
        <span className="text-sm font-normal text-slate-400">
          · {STYLE_HINTS[style]} {held === 0 ? 'None held up on new data.' : ''}
        </span>
      </h3>
      {playbooks.length > 0 && (
        <ul aria-label={`${STYLE_LABELS[style]} playbooks`} className="space-y-3">
          {playbooks.map((p) => (
            <PlaybookCard
              key={p.id}
              p={p}
              candidates={candidates}
              searchId={searchId}
              window={window}
              inUse={adopted.some((a) => a.playbookId === p.id)}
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
            searchId={searchId}
            window={window}
            inUse={adopted.some((a) => a.candidateId === c.id)}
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
    </div>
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
        <div className="flex shrink-0 flex-col items-end gap-1">
          <button
            type="button"
            disabled={p.verdict === 'FAILED' || inUse || adopt.isPending}
            onClick={() => adopt.mutate()}
            title={
              p.verdict === 'FAILED'
                ? 'It lost money on the months it never saw, so it cannot be adopted.'
                : 'Use this playbook for ' + STYLE_LABELS[p.style] + ' on ' + assetName(p.symbol)
            }
            className="rounded-md bg-emerald-600 px-3 py-1.5 text-sm font-semibold text-white hover:bg-emerald-500 disabled:opacity-40"
          >
            {inUse ? 'Adopted' : 'Adopt playbook'}
          </button>
          {adopt.error && (
            <p role="alert" className="max-w-56 text-right text-xs text-rose-300">
              {errorText(adopt.error, 'Could not adopt it.')}
            </p>
          )}
        </div>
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
    <li className="rounded-xl border border-slate-800 bg-slate-900/60 p-4">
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
        <div className="flex shrink-0 flex-col items-end gap-1">
          <button
            type="button"
            disabled={c.verdict === 'FAILED' || inUse || adopt.isPending}
            onClick={() => adopt.mutate()}
            title={
              c.verdict === 'FAILED'
                ? 'It lost money on the months it never saw, so it cannot be adopted.'
                : 'Use this for ' + STYLE_LABELS[c.style] + ' on ' + assetName(c.symbol)
            }
            className="rounded-md bg-emerald-600 px-3 py-1.5 text-sm font-semibold text-white hover:bg-emerald-500 disabled:opacity-40"
          >
            {inUse ? 'Adopted' : 'Adopt'}
          </button>
          {adopt.error && (
            <p role="alert" className="max-w-56 text-right text-xs text-rose-300">
              {errorText(adopt.error, 'Could not adopt it.')}
            </p>
          )}
        </div>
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
