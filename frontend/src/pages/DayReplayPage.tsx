import { WorkspaceTitle } from '../components/Workspace'
import { PageTabs } from '../components/PageTabs'
import { CHARTS_TABS } from '../lib/areas'
import { useQuery } from '@tanstack/react-query'
import { useEffect, useMemo, useRef, useState } from 'react'
import { Link } from 'react-router'
import type { DayReplay, ReplayPlanView } from '../api/dayReplayTypes'
import { fetchDayReplay } from '../api/reportsApi'
import { AsOfSnapshot } from '../components/AsOfSnapshot'
import { CandleChart } from '../components/CandleChart'
import { LearningIdeasSection } from '../components/LearningIdeasSection'
import { PlanComparisonSection } from '../components/PlanComparisonSection'
import { useInstruments } from '../hooks/useInstruments'
import { useReplayClock } from '../hooks/useReplayClock'
import {
  clockText,
  EVENT_LABELS,
  frameAt,
  nextMoment,
  seconds,
  SPEEDS,
  startClock,
  toReplayBars,
  WHAT_IF_LABELS,
  yesterday,
} from '../lib/dayReplay'
import { instrumentName } from '../lib/instruments'
import { tradePath } from '../lib/trades'
import { formatR, rTone } from '../lib/whatIf'

/** Instruments offered when the instrument list has not loaded. */
const FALLBACK_SYMBOLS = ['XAUTUSD', 'BTCUSD']

/**
 * Replay a day (/replay, ADR-0066): pick an instrument and a past day, then watch it rebuild on
 * the chart minute by minute at 10x (or faster): the AI's plans appear as lines when it drew them,
 * triggers, entries, targets and exits as markers, and the timeline explains each moment. Below the
 * chart (R17, U09): what happened vs "if left to run", a frozen "only what was known then" view and
 * the trader's improvement ideas.
 */
export function DayReplayPage() {
  const instruments = useInstruments()
  const symbols = Object.keys(instruments).length > 0 ? Object.keys(instruments) : FALLBACK_SYMBOLS
  const [symbol, setSymbol] = useState(symbols[0])
  const [date, setDate] = useState(() => yesterday(Date.now()))
  const [asked, setAsked] = useState<{ symbol: string; date: string } | null>(null)
  const day = useQuery({
    queryKey: ['reports', 'day-replay', asked?.symbol, asked?.date],
    queryFn: () => fetchDayReplay(asked!.symbol, asked!.date),
    enabled: asked != null,
    staleTime: 300_000,
  })
  const [today] = useState(() => yesterday(Date.now() + 24 * 3600 * 1000))

  return (
    <div className="max-w-7xl space-y-4">
      <WorkspaceTitle area="Prices and charts" title="Replay a day" />
      <PageTabs label="Charts" tabs={CHARTS_TABS} />
      <div className="flex flex-wrap items-end justify-between gap-3">
        <p className="text-sm text-slate-400">
          Watch a past day again: the AI's plans, the triggers, the entries and the exits, minute by
          minute.
        </p>
        <form
          className="flex flex-wrap items-end gap-2"
          onSubmit={(e) => {
            e.preventDefault()
            setAsked({ symbol, date })
          }}
        >
          <label className="text-xs text-slate-400">
            Market
            <select
              value={symbol}
              onChange={(e) => setSymbol(e.target.value)}
              className="mt-1 block rounded-md border border-slate-700 bg-slate-900 px-2 py-1.5 text-sm text-white"
            >
              {symbols.map((s) => (
                <option key={s} value={s}>
                  {instrumentName(s) ?? s}
                </option>
              ))}
            </select>
          </label>
          <label className="text-xs text-slate-400">
            Day (IST)
            <input
              type="date"
              value={date}
              max={today}
              onChange={(e) => setDate(e.target.value)}
              className="mt-1 block rounded-md border border-slate-700 bg-slate-900 px-2 py-1.5 text-sm text-white"
            />
          </label>
          <button
            type="submit"
            disabled={day.isFetching}
            className="rounded-md bg-sky-600 px-3 py-1.5 text-sm font-medium text-white hover:bg-sky-500 disabled:opacity-50"
          >
            {day.isFetching ? 'Loading…' : 'Load day'}
          </button>
        </form>
      </div>
      {asked == null && (
        <p className="rounded-lg border border-slate-800 bg-slate-900 p-4 text-sm text-slate-400">
          Pick a market and a day, then press Load day. The first load of a day can take a few
          seconds while its minute-by-minute prices are fetched.
        </p>
      )}
      {day.isError && (
        <p className="rounded-lg border border-rose-500/40 bg-rose-500/10 p-4 text-sm text-rose-200">
          {day.error instanceof Error ? day.error.message : 'Could not load that day.'}
        </p>
      )}
      {day.data && <Player key={`${day.data.symbol}-${day.data.date}`} day={day.data} />}
    </div>
  )
}

/** The chart, the playback controls, the timeline and the plans of one loaded day. */
function Player({ day }: { day: DayReplay }) {
  const bars = useMemo(() => toReplayBars(day), [day])
  const start = useMemo(() => startClock(day), [day])
  const end = seconds(day.to)
  const { clock, playing, speed, play, pause, seek, setSpeed } = useReplayClock(start, end)
  const frame = useMemo(() => frameAt(day, bars, clock), [day, bars, clock])
  const next = nextMoment(day, clock)
  const name = instrumentName(day.symbol) ?? day.symbol

  if (day.candles.length === 0) {
    return (
      <p className="rounded-lg border border-slate-800 bg-slate-900 p-4 text-sm text-slate-400">
        No prices are stored for {name} on {day.date}.
      </p>
    )
  }
  return (
    <div className="grid gap-4 lg:grid-cols-[1fr_22rem]">
      <div className="space-y-3">
        <div className="overflow-hidden rounded-lg border border-slate-800 bg-slate-900">
          <CandleChart
            bars={frame.bars}
            levels={frame.levels}
            markers={frame.markers}
            zone={frame.zone}
            resetKey={`${day.symbol}-${day.date}`}
            title={`${name} · ${day.candleSize} · ${day.date}`}
            heightClass="h-[26rem]"
            visibleBars={180}
            emas={[]}
            showVolume={false}
          />
        </div>
        <div className="flex flex-wrap items-center gap-3 rounded-lg border border-slate-800 bg-slate-900 p-3">
          <button
            type="button"
            onClick={playing ? pause : play}
            className="w-20 rounded-md bg-sky-600 px-3 py-1.5 text-sm font-medium text-white hover:bg-sky-500"
          >
            {playing ? 'Pause' : 'Play'}
          </button>
          <div role="tablist" aria-label="Speed" className="flex rounded-lg bg-slate-950 p-1">
            {SPEEDS.map((s) => (
              <button
                key={s}
                role="tab"
                aria-selected={speed === s}
                onClick={() => setSpeed(s)}
                className={`rounded-md px-2.5 py-1 text-sm ${
                  speed === s ? 'bg-slate-700 text-white' : 'text-slate-400 hover:text-white'
                }`}
              >
                {s}x
              </button>
            ))}
          </div>
          <button
            type="button"
            disabled={next == null}
            onClick={() => next != null && seek(next)}
            className="rounded-md border border-slate-700 px-3 py-1.5 text-sm text-slate-200 hover:bg-slate-800 disabled:opacity-40"
          >
            Next moment ⏭
          </button>
          <span
            aria-label="Replay time"
            className="ml-auto font-mono text-lg tabular-nums text-white"
          >
            {clockText(clock, day.zone)} <span className="text-xs text-slate-400">IST</span>
          </span>
          <input
            type="range"
            aria-label="Time of day"
            min={seconds(day.from)}
            max={end}
            step={60}
            value={Math.floor(clock)}
            onChange={(e) => seek(Number(e.target.value))}
            className="w-full accent-sky-500"
          />
        </div>
        {day.note && <p className="text-xs text-amber-300">{day.note}</p>}
        <Plans
          plans={day.plans}
          clock={clock}
          zone={day.zone}
          end={end}
          jump={(at) => {
            pause()
            seek(at)
          }}
        />
        <PlanComparisonSection symbol={day.symbol} date={day.date} />
        <AsOfSnapshot day={day} clock={clock} />
        <LearningIdeasSection day={day} clock={clock} />
      </div>
      <Timeline day={day} current={frame.current} onPick={(at) => seek(at)} />
    </div>
  )
}

/** Every moment of the day; past ones are bright, the latest is highlighted and kept in view. */
function Timeline({
  day,
  current,
  onPick,
}: {
  day: DayReplay
  current: number
  onPick: (at: number) => void
}) {
  const active = useRef<HTMLLIElement | null>(null)
  useEffect(() => {
    active.current?.scrollIntoView?.({ block: 'nearest' })
  }, [current])
  return (
    <aside
      aria-label="What happened"
      className="max-h-[40rem] overflow-y-auto rounded-lg border border-slate-800 bg-slate-900 p-3"
    >
      <h2 className="mb-2 card-title">What happened</h2>
      {day.events.length === 0 ? (
        <p className="text-sm text-slate-400">No plans or trades on this day.</p>
      ) : (
        <ol className="space-y-2">
          {day.events.map((e, i) => {
            const label = EVENT_LABELS[e.kind]
            const at = seconds(e.at)
            return (
              <li
                key={`${e.at}-${i}`}
                ref={i === current ? active : undefined}
                className={`rounded-md p-2 text-sm ${
                  i === current
                    ? 'bg-sky-500/15 ring-1 ring-sky-500/50'
                    : i < current
                      ? 'text-slate-200'
                      : 'text-slate-500'
                }`}
              >
                <button type="button" onClick={() => onPick(at)} className="w-full text-left">
                  <span className="font-mono text-xs tabular-nums">{clockText(at, day.zone)}</span>{' '}
                  <span className="font-medium">
                    {label.icon} {label.title}
                  </span>
                  <span className="mt-0.5 block text-xs leading-snug">{e.text}</span>
                </button>
                {e.tradeId != null && (
                  <Link
                    to={tradePath(e.tradeId)}
                    className="mt-1 inline-block text-xs text-sky-300 hover:underline"
                  >
                    Open the trade
                  </Link>
                )}
              </li>
            )
          })}
        </ol>
      )}
    </aside>
  )
}

/** The day's plans with how each ended and what it would have done if left to run. */
const evidence = {
  RETEST: 'Trigger retested inside the chase limit',
  STOP_SEEN: 'Stop reached before a confirmed retest',
  TARGET_SEEN: 'Target reached before a confirmed retest',
  AMBIGUOUS: 'Intrabar sequence uncertain',
  PENDING: 'Observation window still open',
  DATA_GAP: 'Missing or duplicate minute',
  NO_FULL_MINUTE: 'No complete minute before expiry',
  NO_CONFIRMED_RETEST: 'No qualifying close before expiry',
}
function Plans({
  plans,
  clock,
  zone,
  end,
  jump,
}: {
  plans: ReplayPlanView[]
  clock: number
  zone: string
  end: number
  jump: (at: number) => void
}) {
  const [filter, setFilter] = useState('All')
  const shadowMode = filter === 'Shadow'
  const observed = shadowMode
    ? plans.filter(
        ({ plan, shadow }) =>
          shadow &&
          plan.closedAt &&
          Date.parse(plan.closedAt) <= Date.parse(shadow.observedAt) &&
          Date.parse(shadow.observedAt) <= clock * 1000,
      )
    : []
  const retests = observed.filter(({ shadow }) => shadow?.state === 'RETEST').length
  const uncertain = observed.filter(
    ({ shadow }) => shadow && ['AMBIGUOUS', 'DATA_GAP', 'NO_FULL_MINUTE'].includes(shadow.state),
  ).length
  const pending = observed.filter(({ shadow }) => shadow?.state === 'PENDING').length
  const visible = shadowMode
    ? observed.sort((a, b) => Date.parse(b.shadow!.observedAt) - Date.parse(a.shadow!.observedAt))
    : plans.filter(
        ({ plan }) =>
          filter === 'All' ||
          (filter === 'Fired' && plan.status === 'FIRED') ||
          (filter === 'Replaced' && plan.status === 'REPLACED') ||
          (filter === 'Expired' && plan.status === 'EXPIRED') ||
          (filter === 'Invalidated' && plan.status === 'STOPPED_OUT_FIRST'),
      )
  function point(label: string, iso: string, id: number) {
    const at = Date.parse(iso) / 1000
    if (!(at <= end)) return null
    return (
      <button
        type="button"
        aria-label={`Jump to plan ${id} ${label}`}
        onClick={() => jump(at)}
        className="rounded px-1 py-1 font-mono text-xs text-cyan-300 hover:bg-cyan-950 focus-visible:outline-cyan-300"
      >
        {label} {clockText(at, zone)}
      </button>
    )
  }

  if (plans.length === 0) {
    return null
  }
  return (
    <section
      aria-label="The AI's plans"
      className="rounded-lg border border-slate-800 bg-slate-900 p-3"
    >
      <div className="flex flex-wrap items-center justify-between gap-2">
        <h2 className="card-title">
          {shadowMode
            ? 'Shadow review · ' + observed.length + ' observed'
            : `Plan review · ${visible.length}/${plans.length}`}
        </h2>
        <div
          role="group"
          aria-label="Filter plans"
          className="flex flex-wrap gap-1 rounded bg-slate-950 p-1"
        >
          {['All', 'Fired', 'Replaced', 'Expired', 'Invalidated', 'Shadow'].map((f) => (
            <button
              type="button"
              key={f}
              aria-pressed={filter === f}
              onClick={() => setFilter(f)}
              className="rounded px-2 py-1 text-xs text-slate-400 aria-pressed:bg-slate-700 aria-pressed:text-white"
            >
              {f}
            </button>
          ))}
        </div>
      </div>
      {shadowMode ? (
        <div className="my-3 text-xs">
          <div className="grid grid-cols-2 gap-2 rounded-md bg-slate-950 p-3 sm:grid-cols-4">
            {(
              [
                ['Retested', retests],
                ['No retest', observed.length - retests - uncertain - pending],
                ['Uncertain', uncertain],
                ['Pending', pending],
              ] as const
            ).map(([label, count]) => (
              <div key={label} className="flex items-center justify-between gap-2 px-1">
                <span className="text-slate-400">{label}</span>
                <strong className="font-mono text-cyan-200">{count}</strong>
              </div>
            ))}
          </div>
          <p className="mt-2 leading-5 text-slate-400">
            Chase skips with evidence by {clockText(clock, zone)} · Newest first. A retest is a
            price observation only.
          </p>
        </div>
      ) : (
        <p className="my-2 text-xs text-slate-400">
          Full-day outcomes · Select a time to pause and inspect the chart. Hypothetical R uses
          planned risk and includes fees.
        </p>
      )}
      {!visible.length && (
        <p className="py-3 text-sm text-slate-400">
          {shadowMode ? 'No shadow observations at this replay time.' : 'No matching plans.'}
        </p>
      )}
      <ul className="max-h-96 divide-y divide-slate-800 overflow-y-auto text-sm tabular-nums">
        {visible.map(({ plan, whatIf, whatIfR, shadow }) => (
          <li key={plan.id} className="py-2">
            <div className="grid grid-cols-2 items-baseline gap-x-3 gap-y-1 xl:grid-cols-[1fr_1fr_1.5fr]">
              <div>
                <span className={plan.direction === 'LONG' ? 'text-emerald-300' : 'text-rose-300'}>
                  {plan.direction === 'LONG' ? 'Buy' : 'Sell'} at {plan.trigger}
                </span>
                <p className="text-xs text-slate-400">
                  {plan.strategy ?? plan.setupType.replaceAll('_', ' ')} · {plan.conviction}/5
                </p>
              </div>
              <div className="text-xs text-slate-300">
                Stop {plan.stop}
                <p>
                  TP {[plan.target1, plan.target2, plan.target3].filter((v) => v > 0).join(' / ')}
                </p>
              </div>
              <div className="col-span-2 text-xs xl:col-span-1">
                <strong>
                  {plan.status === 'FIRED'
                    ? 'Fired'
                    : plan.status.toLowerCase().replaceAll('_', ' ')}
                </strong>
                {!shadowMode && (
                  <p className={rTone(whatIfR)}>
                    {whatIf ? `If left to run: ${WHAT_IF_LABELS[whatIf] ?? whatIf}` : ''}
                    {whatIfR != null && ` (${formatR(whatIfR)})`}
                  </p>
                )}
              </div>
            </div>
            <div className="flex flex-wrap gap-2">
              {point('Armed', plan.createdAt, plan.id)}
              {plan.closedAt && point(shadowMode ? 'Skipped' : 'Ended', plan.closedAt, plan.id)}
              {shadowMode && shadow && point('Observed', shadow.observedAt, plan.id)}
            </div>
            <details className="text-xs text-slate-400">
              <summary className="cursor-pointer">Decision evidence</summary>
              <p>{plan.reason}</p>
              {plan.closedDetail && <p>{plan.closedDetail}</p>}
            </details>
            {shadow && Date.parse(shadow.observedAt) <= clock * 1000 && (
              <div className="mt-1 w-full rounded border border-slate-800 bg-slate-950/70 p-2 text-xs text-slate-300">
                <strong className="text-cyan-300">Chase skipped · Shadow replay</strong>
                <p>
                  {evidence[shadow.state]}
                  {shadow.close != null && ` · Close ${shadow.close}`} ·{' '}
                  <time dateTime={shadow.observedAt}>{shadow.observedAt}</time>
                </p>
                {shadowMode && plan.closedAt && (
                  <p className="my-1 font-mono">
                    {Math.floor((Date.parse(shadow.observedAt) - Date.parse(plan.closedAt)) / 1000)}
                    s after skip
                    {shadow.state === 'RETEST' && shadow.close != null && (
                      <>
                        {' '}
                        ·{' '}
                        {(
                          (plan.target1 - shadow.close) *
                          (plan.direction === 'LONG' ? 1 : -1)
                        ).toFixed(2)}{' '}
                        pts to TP1 before costs
                      </>
                    )}
                  </p>
                )}
                <p className="text-slate-400">
                  Complete minutes after the skip only. No fill, risk approval or P&amp;L inferred.
                </p>
              </div>
            )}
          </li>
        ))}
      </ul>
    </section>
  )
}
