import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import {
  fetchAiScoreboard,
  fetchAiTestOptions,
  fetchAiTests,
  startAiTest,
  stopAiTest,
} from '../api/aiTestApi'
import type {
  AiScoreboard,
  AiTest,
  AiTestOptions,
  AiTestVerdict,
  VersionResult,
} from '../api/aiTestTypes'
import { ApiError } from '../api/http'
import {
  comparisonVerdict,
  forecastVerdict,
  NOT_RECORDED,
  signedRisk,
  testCost,
  testStatus,
  tradeVerdict,
  usd,
  vetoVerdict,
  whatItCanShow,
} from '../lib/aiTest'
import { assetName } from '../lib/decisions'
import { formatClock } from '../lib/discipline'

/** Key of everything about these tests, so one refresh covers all. */
const KEY = ['ai-tests'] as const

/** How often a running test is looked at, in milliseconds. */
const POLL_MS = 15_000

/** Error text from a failed call: the server's explanation when it gave one. */
function errorText(error: unknown, fallback: string): string {
  return error instanceof ApiError && error.detail ? error.detail : fallback
}

/** Colour of a result; only a proven one is green or red. */
function tone(verdict: AiTestVerdict): string {
  return verdict === 'BETTER'
    ? 'text-emerald-300'
    : verdict === 'WORSE'
      ? 'text-rose-300'
      : 'text-slate-100'
}

/**
 * Test the AI (ADR-0137): asks the AI about random past moments it cannot remember and compares its
 * forecasts and trades with guessing. Starting a test costs money inside the daily AI limit, so the
 * cost is shown first. Nothing here places an order or changes the live instructions.
 */
export function AiTestTab() {
  const tests = useQuery({
    queryKey: [...KEY, 'list'],
    queryFn: fetchAiTests,
    refetchInterval: (q) => (q.state.data?.some((t) => t.active) ? POLL_MS : false),
  })
  const active = tests.data?.find((t) => t.active)
  const newest = tests.data?.[0]
  const options = useQuery({
    // Read again when a test starts or ends: the price per answer and today's free money change.
    queryKey: [...KEY, 'options', newest?.id, newest?.active],
    queryFn: fetchAiTestOptions,
    placeholderData: keepPreviousData,
  })
  const board = useQuery({
    // The newest test's progress is in the key, so the results are read again when answers arrive.
    queryKey: [...KEY, 'scoreboard', newest?.id, newest?.answered],
    queryFn: fetchAiScoreboard,
    enabled: tests.isSuccess,
    placeholderData: keepPreviousData,
  })

  if (options.isError || tests.isError) {
    return <p className="text-sm text-rose-300">Could not load the AI tests.</p>
  }
  if (!options.data || !tests.data) {
    return <p className="text-slate-400">Loading…</p>
  }
  return (
    <div className="space-y-6">
      {active ? (
        <RunningTest test={active} />
      ) : (
        <>
          <StartForm key={options.data.model} options={options.data} />
          <StartVetoTest options={options.data} />
        </>
      )}
      {board.isError && <p className="text-sm text-rose-300">Could not load the results.</p>}
      {board.data && <Results board={board.data} />}
      <PastTests tests={tests.data.filter((t) => !t.active)} />
      <HowItWorks options={options.data} />
    </div>
  )
}

/** Choose size, markets and versions; see the cost; start. */
function StartForm({ options }: { options: AiTestOptions }) {
  const client = useQueryClient()
  const [moments, setMoments] = useState(options.sizes[1]?.moments ?? options.sizes[0]?.moments)
  const [symbols, setSymbols] = useState(options.symbols)
  const [versions, setVersions] = useState(options.versions.map((v) => v.tag))
  const start = useMutation({
    mutationFn: () => startAiTest({ symbols, moments, versions }),
    onSuccess: () => client.invalidateQueries({ queryKey: KEY }),
  })
  const size = options.sizes.find((s) => s.moments === moments)
  const cost = testCost(options, moments, versions.length)
  const ready = versions.length > 0 && symbols.length > 0
  const toggle = (list: string[], item: string) =>
    list.includes(item) ? list.filter((x) => x !== item) : [...list, item]
  const chip = (on: boolean) =>
    `rounded-md border px-3 py-1.5 text-sm ${
      on ? 'border-sky-500/60 bg-sky-500/10 text-slate-100' : 'border-slate-700 text-slate-400'
    }`

  return (
    <section aria-label="Start a test" className="space-y-4 surface p-4">
      <div>
        <h2 className="text-lg font-semibold">Does the AI predict better than guessing?</h2>
        <p className="mt-1 max-w-3xl text-sm text-slate-300">
          The AI reads random past moments it cannot remember. Its calls are then compared with what
          really happened. No orders are placed and your live AI stays as it is.
        </p>
      </div>
      <fieldset>
        <legend className="text-sm text-slate-300">Past moments</legend>
        <div className="mt-1 flex flex-wrap gap-2">
          {options.sizes.map((s) => (
            <button
              key={s.moments}
              type="button"
              aria-pressed={s.moments === moments}
              onClick={() => setMoments(s.moments)}
              className={chip(s.moments === moments)}
            >
              {s.moments}
            </button>
          ))}
        </div>
        {size && <p className="mt-2 text-xs text-slate-400">{whatItCanShow(size.provablePct)}</p>}
      </fieldset>
      <fieldset>
        <legend className="text-sm text-slate-300">Markets</legend>
        <div className="mt-1 flex flex-wrap gap-2">
          {options.symbols.map((s) => (
            <button
              key={s}
              type="button"
              aria-pressed={symbols.includes(s)}
              onClick={() => setSymbols(toggle(symbols, s))}
              className={chip(symbols.includes(s))}
            >
              {assetName(s)}
            </button>
          ))}
        </div>
      </fieldset>
      <fieldset>
        <legend className="text-sm text-slate-300">Instructions to compare</legend>
        <div className="mt-1 grid gap-2 sm:grid-cols-2">
          {options.versions.map((v) => (
            <label
              key={v.tag}
              className={`cursor-pointer rounded-lg border p-3 ${
                versions.includes(v.tag) ? 'border-sky-500/60 bg-sky-500/10' : 'border-slate-700'
              }`}
            >
              <input
                type="checkbox"
                checked={versions.includes(v.tag)}
                onChange={() => setVersions(toggle(versions, v.tag))}
                className="mr-2"
              />
              <span className="text-sm font-medium text-slate-100">{v.name}</span>
              <span className="mt-1 block text-xs text-slate-400">{v.summary}</span>
            </label>
          ))}
        </div>
      </fieldset>
      <div className="flex flex-wrap items-center gap-x-4 gap-y-2">
        <button
          type="button"
          disabled={!ready || start.isPending || options.unavailable != null}
          onClick={() => start.mutate()}
          className="rounded-md bg-sky-600 px-4 py-2 text-sm font-semibold text-white hover:bg-sky-500 disabled:opacity-50"
        >
          {start.isPending ? 'Starting…' : `Start for about ${usd(cost.expected)}`}
        </button>
        <p className="text-sm text-slate-300">
          Never more than {usd(cost.most)}. It uses only what live trading leaves of the daily AI
          limit: {usd(options.freeTodayUsd)} today. The rest waits for another day.
        </p>
      </div>
      {options.unavailable && (
        <p role="note" className="text-sm text-amber-200">
          {options.unavailable}
        </p>
      )}
      {start.error && (
        <p role="alert" className="text-sm text-rose-300">
          {errorText(start.error, 'The test could not start.')}
        </p>
      )}
    </section>
  )
}

/** Asks the AI about past trades of the strategies, to see whether its veto helps (ADR-0142). */
function StartVetoTest({ options }: { options: AiTestOptions }) {
  const client = useQueryClient()
  const [signals, setSignals] = useState(options.sizes[1]?.moments ?? options.sizes[0]?.moments)
  const start = useMutation({
    mutationFn: () =>
      startAiTest({ symbols: options.symbols, moments: signals, versions: [], signals: true }),
    onSuccess: () => client.invalidateQueries({ queryKey: KEY }),
  })
  const cost = testCost(options, signals, 1)
  return (
    <section aria-label="Test the veto" className="space-y-4 surface p-4">
      <div>
        <h2 className="text-lg font-semibold">Does the AI turn down the right strategy trades?</h2>
        <p className="mt-1 max-w-3xl text-sm text-slate-300">
          With the real account a strategy only trades when the AI agrees. On the testnet it trades
          without asking. This asks the AI about past trades of your strategies and of others your
          searches found, and compares the ones it agrees with to the ones it turns down.
        </p>
      </div>
      <div role="group" aria-label="Past trades" className="flex flex-wrap items-center gap-2">
        <span className="text-sm text-slate-300">Past trades</span>
        {options.sizes.map((s) => (
          <button
            key={s.moments}
            type="button"
            aria-pressed={s.moments === signals}
            onClick={() => setSignals(s.moments)}
            className={`rounded-md border px-3 py-1.5 text-sm ${
              s.moments === signals
                ? 'border-sky-500/60 bg-sky-500/10 text-slate-100'
                : 'border-slate-700 text-slate-400'
            }`}
          >
            {s.moments}
          </button>
        ))}
      </div>
      <div className="flex flex-wrap items-center gap-x-4 gap-y-2">
        <button
          type="button"
          disabled={start.isPending || options.unavailable != null}
          onClick={() => start.mutate()}
          className="rounded-md bg-sky-600 px-4 py-2 text-sm font-semibold text-white hover:bg-sky-500 disabled:opacity-50"
        >
          {start.isPending ? 'Starting…' : `Test the veto for about ${usd(cost.expected)}`}
        </button>
        <p className="text-sm text-slate-300">
          Never more than {usd(cost.most)}, and less when there are fewer past trades.
        </p>
      </div>
      {start.error && (
        <p role="alert" className="text-sm text-rose-300">
          {errorText(start.error, 'The test could not start.')}
        </p>
      )}
    </section>
  )
}

/** The running test: progress, cost so far and a stop button. */
function RunningTest({ test }: { test: AiTest }) {
  const client = useQueryClient()
  const stop = useMutation({
    mutationFn: () => stopAiTest(test.id),
    onSuccess: () => client.invalidateQueries({ queryKey: KEY }),
  })
  const done = test.answered + test.failed
  return (
    <section aria-label="Running test" className="space-y-3 surface p-4">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <h2 className="text-lg font-semibold">
          {test.questions === 0 ? 'Getting ready' : `${done} of ${test.questions} answers in`}
        </h2>
        <button
          type="button"
          disabled={stop.isPending}
          onClick={() => stop.mutate()}
          className="rounded-md border border-slate-600 px-3 py-1.5 text-sm text-slate-200 hover:border-slate-400 disabled:opacity-50"
        >
          {stop.isPending ? 'Stopping…' : 'Stop the test'}
        </button>
      </div>
      <div
        role="progressbar"
        aria-label="Answers in"
        aria-valuenow={done}
        aria-valuemin={0}
        aria-valuemax={test.questions}
        className="h-2 overflow-hidden rounded-full bg-slate-700"
      >
        <div
          className="h-full rounded-full bg-sky-500"
          style={{ width: `${(100 * done) / Math.max(test.questions, 1)}%` }}
        />
      </div>
      <p className="text-sm text-slate-300">{test.note ?? 'Working…'}</p>
      <p className="text-xs text-slate-400">
        Expected to cost about {usd(test.estimatedUsd)}, never more than {usd(test.maxUsd)}.{' '}
        {usd(test.spentUsd)} is used or held back until the answers are in; what is not needed is
        given back. You can leave this page; it goes on by itself.
      </p>
      {stop.error && (
        <p role="alert" className="text-sm text-rose-300">
          {errorText(stop.error, 'The test could not be stopped.')}
        </p>
      )}
    </section>
  )
}

/** What all answers so far say, one card per version. */
function Results({ board }: { board: AiScoreboard }) {
  const tested = board.versions.filter((v) => v.answers > 0)
  const { veto } = board
  const judged = veto.agreed + veto.rejected
  if (tested.length === 0 && judged === 0) {
    return null
  }
  const comparisons = board.comparisons.filter((c) => c.moments > 0)
  return (
    <section aria-label="Results" className="space-y-3">
      <div>
        <h2 className="text-lg font-semibold">Results so far</h2>
        <p className="text-sm text-slate-400">All your tests added together.</p>
      </div>
      <div className="grid gap-3 md:grid-cols-2">
        {tested.map((v) => (
          <VersionCard key={v.tag} version={v} />
        ))}
      </div>
      {comparisons.map((c) => (
        <p key={c.tag} className="surface p-4 text-sm text-slate-200">
          {comparisonVerdict(c)}
        </p>
      ))}
      {judged > 0 && (
        <article aria-label="The AI's veto" className="space-y-2 surface p-4">
          <h3 className="font-semibold">The AI&apos;s veto on strategy trades</h3>
          <p className="text-sm text-slate-300">
            It agreed with {veto.agreed} of {judged} past trades. {vetoVerdict(veto)}
          </p>
          <p className="text-xs text-slate-400">
            All {judged} together made {signedRisk(veto.allR)} on average. 1R is the amount risked.
          </p>
        </article>
      )}
    </section>
  )
}

/** One version against guessing: forecasts first, then trades. */
function VersionCard({ version }: { version: VersionResult }) {
  const { forecasts: f, trades: t } = version
  return (
    <article aria-label={version.name} className="space-y-3 surface p-4">
      <h3 className="font-semibold">
        {version.name}
        {version.live && <span className="ml-2 text-xs font-normal text-slate-400">in use</span>}
      </h3>
      <div>
        <div className="text-xs text-slate-400">Up or down, 4 hours ahead</div>
        {f.count > 0 && (
          <div className={`mt-1 text-2xl font-bold ${tone(f.verdict)}`}>
            {Math.round(f.rightPct)}% right
          </div>
        )}
        <p className="mt-1 text-sm text-slate-300">{forecastVerdict(version)}</p>
      </div>
      <div>
        <div className="text-xs text-slate-400">Its trades, after costs</div>
        {t.trades > 0 && (
          <div className={`mt-1 text-2xl font-bold ${tone(t.verdict)}`}>
            {signedRisk(t.edgeR)} over random
          </div>
        )}
        <p className="mt-1 text-sm text-slate-300">{tradeVerdict(version)}</p>
      </div>
      <details className="text-sm text-slate-400">
        <summary className="cursor-pointer text-slate-300">Numbers</summary>
        <dl className="mt-2 space-y-1">
          <Row label="Answers" value={String(version.answers)} />
          <Row label="Forecasts that leaned to a side" value={String(f.count)} />
          <Row
            label="Real share right, almost surely"
            value={
              f.count === 0
                ? '-'
                : `${Math.max(0, Math.round(f.rightPct - f.marginPct))}% to ${Math.min(100, Math.round(f.rightPct + f.marginPct))}%`
            }
          />
          <Row label="Trades" value={`${t.trades} from ${t.reads} answers`} />
          <Row label="Average trade (1R is the amount risked)" value={signedRisk(t.averageR)} />
          <Row
            label="Real lead over random, almost surely"
            value={
              t.reads < 2
                ? '-'
                : `${signedRisk(t.edgeR - t.marginR)} to ${signedRisk(t.edgeR + t.marginR)}`
            }
          />
        </dl>
      </details>
    </article>
  )
}

/** One line of the numbers. */
function Row({ label, value }: { label: string; value: string }) {
  return (
    <div className="flex justify-between gap-3">
      <dt>{label}</dt>
      <dd className="text-right text-slate-200">{value}</dd>
    </div>
  )
}

/** Ended tests, one line each. */
function PastTests({ tests }: { tests: AiTest[] }) {
  if (tests.length === 0) {
    return null
  }
  return (
    <section aria-label="Earlier tests" className="space-y-2">
      <h2 className="text-lg font-semibold">Earlier tests</h2>
      <ul className="space-y-2">
        {tests.map((t) => (
          <li key={t.id} className="surface p-3 text-sm">
            <span className="font-medium text-slate-100">{testStatus(t)}</span>
            <span className="text-slate-400">
              {' '}
              · {formatClock(t.startedAt)} · {t.answered} answers · {usd(t.spentUsd)}
            </span>
            {t.note && <span className="block text-slate-300">{t.note}</span>}
          </li>
        ))}
      </ul>
    </section>
  )
}

/** The fine print, closed by default. */
function HowItWorks({ options }: { options: AiTestOptions }) {
  return (
    <details className="rounded-xl border border-slate-800 p-3 text-sm text-slate-300">
      <summary className="cursor-pointer text-slate-200">How it works and what is missing</summary>
      <div className="mt-3 max-w-3xl space-y-3">
        <p>
          Only moments
          {options.cleanFrom ? ` from ${options.cleanFrom} on ` : ' '}
          are used, because the AI ({options.model}) learned from older data and could remember
          those prices. It sees only candles that had closed by then.
        </p>
        <p>
          Each trade passes your live rules and pays fees, spread and slippage. It is compared with
          random entries on the same side with the same stop and target, on the days around it.
        </p>
        <div>
          Not recorded for the past, so the AI is told they are missing. Live reads have them and
          may do better:
          <ul className="mt-1 list-disc pl-5">
            {NOT_RECORDED.map((n) => (
              <li key={n}>{n}</li>
            ))}
          </ul>
        </div>
        <p>
          Funding, open interest, the dollar, yields and crude are shown only to the instructions
          that say so. That way you can see whether they help.
        </p>
        <p>
          A result is called better or worse only when luck would give it about 1 time in 100. Tests
          add to the same score. New instructions are first asked about moments that others already
          answered, so they can be compared; after that, new moments are used.
        </p>
      </div>
    </details>
  )
}
