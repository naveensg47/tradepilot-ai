import { useQuery } from '@tanstack/react-query'
import { useEffect, useMemo, useRef, useState } from 'react'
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
      <div className="flex flex-wrap items-end justify-between gap-3">
        <div>
          <h1 className="text-2xl font-bold">Replay a day</h1>
          <p className="text-sm text-slate-400">
            Watch a past day again: the AI's plans, the triggers, the entries and the exits, minute
            by minute.
          </p>
        </div>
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
        <Plans plans={day.plans} clock={clock} />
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
      <h2 className="mb-2 text-sm font-semibold text-slate-200">What happened</h2>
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
function Plans({ plans, clock }: { plans: ReplayPlanView[]; clock: number }) {
  if (plans.length === 0) {
    return null
  }
  return (
    <section
      aria-label="The AI's plans"
      className="rounded-lg border border-slate-800 bg-slate-900 p-3"
    >
      <h2 className="text-sm font-semibold text-slate-200">The AI's plans this day</h2>
      <p className="mb-2 text-xs text-slate-400">
        "If left to run": each plan replayed on real prices until it would have run out, after fees.
        1 R = the risk it planned.
      </p>
      <ul className="divide-y divide-slate-800 text-sm">
        {plans.map(({ plan, whatIf, whatIfR, shadow }) => (
          <li key={plan.id} className="flex flex-wrap items-baseline gap-x-3 py-1.5">
            <span className={plan.direction === 'LONG' ? 'text-emerald-300' : 'text-rose-300'}>
              {plan.direction === 'LONG' ? 'Buy' : 'Sell'} at {plan.trigger}
            </span>
            <span className="text-xs text-slate-400">
              stop {plan.stop} · TP {plan.target1} / {plan.target2} / {plan.target3} ·{' '}
              {plan.conviction}/5
            </span>
            <span className="text-xs text-slate-300">
              {plan.status === 'FIRED' ? 'Fired' : plan.status.toLowerCase().replace(/_/g, ' ')}
            </span>
            <span className={`ml-auto text-xs ${rTone(whatIfR)}`}>
              {whatIf ? `If left to run: ${WHAT_IF_LABELS[whatIf] ?? whatIf}` : ''}
              {whatIfR != null && ` (${formatR(whatIfR)})`}
            </span>
            {shadow && Date.parse(shadow.observedAt) <= clock * 1000 && (
              <div className="mt-1 w-full rounded border border-slate-800 bg-slate-950/70 p-2 text-xs text-slate-300">
                <strong className="text-cyan-300">Chase skipped · Shadow replay</strong>
                <p>
                  {evidence[shadow.state]}
                  {shadow.close != null && ` · Close ${shadow.close}`} ·{' '}
                  <time dateTime={shadow.observedAt}>{shadow.observedAt}</time>
                </p>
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
