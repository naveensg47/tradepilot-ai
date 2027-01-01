import { aiDayStart } from '../lib/openingBell'
import { WorkspaceTitle } from '../components/Workspace'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useState, type FormEvent } from 'react'
import { ApiError } from '../api/http'
import {
  chooseTradingStyle,
  fetchSignalPolicy,
  fetchTargetCheck,
  fetchTradingStyles,
} from '../api/signalsApi'
import type { StyleRow, TargetCheck, TradingStyle, TradingStyles } from '../api/signalsTypes'
import { SettingsTabs } from '../components/SettingsTabs'
import { assetName } from '../lib/decisions'
import { cadenceLines, sizingLines } from '../lib/signalPolicy'
import {
  bestRow,
  dollars,
  duration,
  points,
  signedPoints,
  STYLE_LABELS,
  STYLES,
  styleHint,
  TIMEFRAME_ADJECTIVES,
  TIMEFRAME_LABELS,
  targetSentence,
} from '../lib/signals'

/** Query key of the trading styles. */
const STYLES_KEY = ['signals', 'styles'] as const

/** Error text from a failed call: the server's explanation when it gave one. */
function errorText(error: unknown, fallback: string): string {
  return error instanceof ApiError && error.detail ? error.detail : fallback
}

/**
 * Settings › Signals (/settings/signals, ADR-0029): how each instrument is traded (Scalp,
 * Intraday or Swing), today's AI spending, and the target check ("how often did my own target come
 * before the stop?").
 */
export function SignalSettingsPage() {
  const styles = useQuery({ queryKey: STYLES_KEY, queryFn: fetchTradingStyles })
  return (
    <div className="settings-layout">
      <WorkspaceTitle area="Settings" title="Signals" />
      <SettingsTabs />
      {styles.isPending && <p className="text-slate-400">Loading…</p>}
      {styles.error && <p className="text-rose-300">Could not load the signal settings.</p>}
      {styles.data && (
        <>
          <TradingStylesSection view={styles.data} />
          <PolicySection />
          <TargetCheckSection symbols={styles.data.instruments.map((r) => r.symbol)} />
        </>
      )}
    </div>
  )
}

/**
 * The policy in effect (U11), read only: how often the AI reads each market and how setup quality
 * sizes a trade, from the server's settings, so nothing here is assumed.
 */
function PolicySection() {
  const policy = useQuery({ queryKey: ['signals', 'policy'], queryFn: fetchSignalPolicy })
  if (policy.isPending) return null
  if (policy.isError) {
    return <p className="text-sm text-rose-300">Could not load the AI and sizing policy.</p>
  }
  return (
    <section aria-label="AI reads and sizing" className="space-y-2">
      <h2 className="text-lg font-semibold">AI reads and sizing</h2>
      <p className="text-xs text-slate-400">
        In effect now. Read only: these come from the server's settings file.
      </p>
      <ul className="list-disc space-y-1 pl-5 text-sm text-slate-300">
        {cadenceLines(policy.data, (s) => assetName(s)).map((line) => (
          <li key={line}>{line}</li>
        ))}
        {sizingLines(policy.data).map((line) => (
          <li key={line}>{line}</li>
        ))}
      </ul>
    </section>
  )
}

/** Trading style per instrument, and today's AI spending. */
function TradingStylesSection({ view }: { view: TradingStyles }) {
  return (
    <section aria-label="Trading style" className="space-y-3">
      <h2 className="text-lg font-semibold">Trading style</h2>
      <p className="text-sm text-slate-300">
        How should the autopilot trade each market? The style sets how quick the trades are and
        where the targets go. Your risk limits stay the same for every style. A change starts at the
        next candle; open trades keep theirs.
      </p>
      {view.instruments.map((row) => (
        <InstrumentStyle key={row.symbol} row={row} view={view} />
      ))}
      <p className="text-sm text-slate-400">
        The AI is only asked when the chart shows a real setup, so quick styles stay inside your{' '}
        {dollars(view.aiDollarsPerDay)} daily AI budget. Spent today: {dollars(view.aiSpentToday)},
        counted from {aiDayStart()}.
      </p>
    </section>
  )
}

/** One instrument's style as a radio group. */
function InstrumentStyle({ row, view }: { row: StyleRow; view: TradingStyles }) {
  const queryClient = useQueryClient()
  const change = useMutation({
    mutationFn: (next: TradingStyle) => chooseTradingStyle(row.symbol, next),
    onSuccess: (next) => queryClient.setQueryData(STYLES_KEY, next),
  })
  const name = assetName(row.symbol)
  return (
    <div className="space-y-2 surface p-4">
      <h3 className="text-sm font-semibold text-slate-200">{name}</h3>
      {row.scalpsOff && <p className="text-sm text-amber-200">{row.scalpsOff}</p>}
      <div
        role="radiogroup"
        aria-label={`${name} trading style`}
        className="grid gap-2 sm:grid-cols-3"
      >
        {STYLES.map((style) => {
          const selected = row.style === style
          const option = view.styles.find((o) => o.name === style)
          return (
            <button
              key={style}
              type="button"
              role="radio"
              aria-checked={selected}
              disabled={change.isPending}
              onClick={() => !selected && change.mutate(style)}
              className={`rounded-lg border p-3 text-left disabled:opacity-50 ${
                selected
                  ? 'border-sky-500/60 bg-sky-500/10'
                  : 'border-slate-700 hover:border-slate-500'
              }`}
            >
              <span className="block text-sm font-medium text-slate-100">
                {selected ? '● ' : '○ '}
                {STYLE_LABELS[style]}
              </span>
              <span className="mt-1 block text-xs text-slate-400">{styleHint(style, row)}</span>
              {option && (
                <span className="mt-1 block text-xs text-slate-500">
                  {TIMEFRAME_LABELS[option.timeframe]} candles
                </span>
              )}
            </button>
          )
        })}
      </div>
      {change.error && (
        <p role="alert" className="text-sm text-rose-300">
          {errorText(change.error, 'Could not change the style.')}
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
    <div className="space-y-3 surface p-4 text-sm">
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
