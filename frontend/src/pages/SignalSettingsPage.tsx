import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useState, type FormEvent } from 'react'
import { ApiError } from '../api/http'
import { chooseSignalTimeframe, fetchSignalTimeframes, fetchTargetCheck } from '../api/signalsApi'
import type {
  SignalTimeframe,
  SignalTimeframes,
  TargetCheck,
  TimeframeRow,
} from '../api/signalsTypes'
import { SettingsTabs } from '../components/SettingsTabs'
import { assetName } from '../lib/decisions'
import {
  aiCostLine,
  bestRow,
  duration,
  points,
  signedPoints,
  TIMEFRAME_ADJECTIVES,
  TIMEFRAME_HINTS,
  TIMEFRAME_LABELS,
  targetSentence,
} from '../lib/signals'

/** Query key of the signal candle sizes. */
const TIMEFRAMES_KEY = ['signals', 'timeframes'] as const

/** Error text from a failed call: the server's explanation when it gave one. */
function errorText(error: unknown, fallback: string): string {
  return error instanceof ApiError && error.detail ? error.detail : fallback
}

/**
 * Settings › Signals (/settings/signals, ADR-0025): which candle size each instrument's signals
 * use, what that costs in AI per day, and the target check ("how often did my own target come
 * before the stop?").
 */
export function SignalSettingsPage() {
  const timeframes = useQuery({ queryKey: TIMEFRAMES_KEY, queryFn: fetchSignalTimeframes })
  return (
    <div className="max-w-3xl space-y-8">
      <h1 className="text-2xl font-bold">Settings · Signals</h1>
      <SettingsTabs />
      {timeframes.isPending && <p className="text-slate-400">Loading…</p>}
      {timeframes.error && <p className="text-rose-300">Could not load the signal settings.</p>}
      {timeframes.data && (
        <>
          <CandleSizes view={timeframes.data} />
          <TargetCheckSection symbols={timeframes.data.instruments.map((r) => r.symbol)} />
        </>
      )}
    </div>
  )
}

/** Candle size per instrument, and the AI cost of the current choices. */
function CandleSizes({ view }: { view: SignalTimeframes }) {
  const cost = aiCostLine(view)
  return (
    <section aria-label="Candle size" className="space-y-3">
      <h2 className="text-lg font-semibold">Candle size</h2>
      <p className="text-sm text-slate-300">
        The AI looks for a trade each time a candle closes. Smaller candles mean quicker trades with
        smaller stops and targets. A change starts at the next candle; open trades keep theirs.
      </p>
      {view.instruments.map((row) => (
        <InstrumentChoice key={row.symbol} row={row} choices={view.choices} />
      ))}
      <p className={`text-sm ${cost.overBudget ? 'text-amber-200' : 'text-slate-400'}`}>
        {cost.text}
        {cost.overBudget &&
          ' This can use up the budget before the day ends; later setups that day are then skipped.'}
      </p>
    </section>
  )
}

/** One instrument's candle size as a radio group. */
function InstrumentChoice({ row, choices }: { row: TimeframeRow; choices: SignalTimeframe[] }) {
  const queryClient = useQueryClient()
  const change = useMutation({
    mutationFn: (next: SignalTimeframe) => chooseSignalTimeframe(row.symbol, next),
    onSuccess: (view) => queryClient.setQueryData(TIMEFRAMES_KEY, view),
  })
  const name = assetName(row.symbol)
  return (
    <div className="space-y-2 rounded-xl border border-slate-800 bg-slate-900/60 p-4">
      <h3 className="text-sm font-semibold text-slate-200">{name}</h3>
      <div
        role="radiogroup"
        aria-label={`${name} candle size`}
        className="grid gap-2 sm:grid-cols-3"
      >
        {choices.map((tf) => {
          const selected = row.timeframe === tf
          return (
            <button
              key={tf}
              type="button"
              role="radio"
              aria-checked={selected}
              disabled={change.isPending}
              onClick={() => !selected && change.mutate(tf)}
              className={`rounded-lg border p-3 text-left disabled:opacity-50 ${
                selected
                  ? 'border-sky-500/60 bg-sky-500/10'
                  : 'border-slate-700 hover:border-slate-500'
              }`}
            >
              <span className="block text-sm font-medium text-slate-100">
                {selected ? '● ' : '○ '}
                {TIMEFRAME_LABELS[tf]}
              </span>
              <span className="mt-1 block text-xs text-slate-400">{TIMEFRAME_HINTS[tf]}</span>
            </button>
          )
        })}
      </div>
      {change.error && (
        <p role="alert" className="text-sm text-rose-300">
          {errorText(change.error, 'Could not change the candle size.')}
        </p>
      )}
    </div>
  )
}

/** The target check: pick an instrument and a target in points, then see past results. */
function TargetCheckSection({ symbols }: { symbols: string[] }) {
  const [symbol, setSymbol] = useState(symbols[0] ?? '')
  const [target, setTarget] = useState('')
  const check = useMutation({
    mutationFn: () => fetchTargetCheck(symbol, target.trim() === '' ? undefined : Number(target)),
  })
  const submit = (event: FormEvent) => {
    event.preventDefault()
    check.mutate()
  }
  const invalid = target.trim() !== '' && !(Number(target) > 0)
  return (
    <section aria-label="Target check" className="space-y-3">
      <h2 className="text-lg font-semibold">Target check</h2>
      <p className="text-sm text-slate-300">
        How often would your own target have been reached before the stop-loss? This replays the
        last 90 days of prices. It costs nothing and changes nothing.
      </p>
      <form onSubmit={submit} className="flex flex-wrap items-end gap-3">
        <label className="text-sm text-slate-300">
          Instrument
          <select
            value={symbol}
            onChange={(e) => setSymbol(e.target.value)}
            className="mt-1 block rounded-md border border-slate-700 bg-slate-950 px-2 py-1 text-sm"
          >
            {symbols.map((s) => (
              <option key={s} value={s}>
                {assetName(s)}
              </option>
            ))}
          </select>
        </label>
        <label className="text-sm text-slate-300">
          Target in points
          <input
            inputMode="decimal"
            value={target}
            placeholder="your usual"
            onChange={(e) => setTarget(e.target.value)}
            className="mt-1 block w-28 rounded-md border border-slate-700 bg-slate-950 px-2 py-1 text-right text-sm"
          />
        </label>
        <button
          type="submit"
          disabled={invalid || check.isPending || symbol === ''}
          className="rounded-md bg-sky-600 px-4 py-1.5 text-sm font-semibold text-white hover:bg-sky-500 disabled:opacity-50"
        >
          {check.isPending ? 'Checking 90 days…' : 'Check'}
        </button>
      </form>
      {check.error && (
        <p role="alert" className="text-sm text-rose-300">
          {errorText(check.error, 'Could not run the check.')}
        </p>
      )}
      {check.data && <TargetCheckResult result={check.data} />}
    </section>
  )
}

/** The answer of the target check. */
function TargetCheckResult({ result }: { result: TargetCheck }) {
  const best = bestRow(result.trendSetups)
  const real = result.signals
  return (
    <div className="space-y-3 rounded-xl border border-slate-800 bg-slate-900/60 p-4 text-sm">
      <p className="text-slate-100">
        {best?.timeframe
          ? `For ${assetName(result.symbol)} at +${points(result.points)} points, ${TIMEFRAME_ADJECTIVES[best.timeframe]} candles did best: ${signedPoints(best.averageResultPoints)} per setup on average.`
          : `For ${assetName(result.symbol)} at +${points(result.points)} points, no candle size came out ahead on average.`}
      </p>
      <table className="w-full text-left">
        <thead className="text-xs text-slate-400">
          <tr>
            <th className="py-1 font-normal">Candle size</th>
            <th className="py-1 font-normal">Reached target first</th>
            <th className="py-1 font-normal">Average per setup</th>
            <th className="py-1 font-normal">Typical stop</th>
            <th className="py-1 font-normal">Typical time to target</th>
          </tr>
        </thead>
        <tbody className="divide-y divide-slate-800">
          {result.trendSetups.map((row) => (
            <tr key={row.timeframe ?? 'mixed'}>
              <td className="py-1.5">{row.timeframe ? TIMEFRAME_LABELS[row.timeframe] : '-'}</td>
              <td className="py-1.5" title={targetSentence(row, result.points)}>
                {row.setups === 0 ? 'Not enough history' : `${row.hitRatePct}% of ${row.setups}`}
              </td>
              <td className="py-1.5">{signedPoints(row.averageResultPoints)}</td>
              <td className="py-1.5">{points(row.medianStopPoints)} points</td>
              <td className="py-1.5">{duration(row.medianMinutesToTarget)}</td>
            </tr>
          ))}
        </tbody>
      </table>
      <p className="text-slate-300">
        {real.setups + real.notFilled === 0
          ? 'The AI made no trades in this period, so only the setups above can be checked.'
          : `The AI's own signals: ${real.setups} filled, ${targetSentence(real, result.points)}`}
      </p>
      <p className="text-xs text-slate-500">
        A setup is a moment the AI was asked about: a trade in the market's direction with the app's
        own stop-loss. These are not trades the AI took. Results are before fees, and when one
        candle touched both the stop and the target we count the stop.
      </p>
    </div>
  )
}
