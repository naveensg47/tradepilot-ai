import type { LiveAnalysis } from '../api/signalsTypes'
import { BIG_PICTURE_MEANING, framesLine } from '../lib/bigPicture'
import { BigPictureBadge } from './BigPictureBadge'
import { formatPriceToTick } from '../lib/format'
import { analysisHeadline, points, STYLE_LABELS, TIMEFRAME_ADJECTIVES } from '../lib/signals'

/** Colour of the headline per verdict. */
const VERDICT_STYLE: Readonly<Record<LiveAnalysis['verdict'], string>> = {
  TRADE: 'border-emerald-500/40 bg-emerald-500/10 text-emerald-200',
  WATCH: 'border-amber-500/40 bg-amber-500/10 text-amber-200',
  STAY_OUT: 'border-slate-700 bg-slate-800/60 text-slate-200',
}

/**
 * "Analyse now" (ADR-0029): a button that runs the autopilot's own rules and the AI on the newest
 * candle, and a card with the answer in plain words. The plan itself is drawn on the chart (red
 * stop zone, green target zone). It never places a trade.
 */
export function AnalyseNowPanel({
  analysis,
  pending,
  error,
  tickSize,
  onAnalyse,
}: {
  analysis: LiveAnalysis | undefined
  pending: boolean
  error: string | null
  tickSize: string | undefined
  onAnalyse: () => void
}) {
  return (
    <section aria-label="Analyse now" className="space-y-3 surface p-4">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h2 className="card-title">Live analysis</h2>
          <p className="text-xs text-slate-400">
            Chart, structure, news and mood, checked now with the autopilot&apos;s own rules. Shows
            the plan on the chart; it does not place a trade.
          </p>
        </div>
        <button
          type="button"
          onClick={onAnalyse}
          disabled={pending}
          className="rounded-md bg-sky-600 px-4 py-1.5 text-sm font-semibold text-white hover:bg-sky-500 disabled:opacity-50"
        >
          {pending ? 'Analysing…' : 'Analyse now'}
        </button>
      </div>
      {error && (
        <p role="alert" className="text-sm text-rose-300">
          {error}
        </p>
      )}
      {analysis && <AnalysisCard analysis={analysis} tickSize={tickSize} />}
    </section>
  )
}

/** The answer: headline, why, and the plan's prices with their distance in points. */
function AnalysisCard({
  analysis: a,
  tickSize,
}: {
  analysis: LiveAnalysis
  tickSize: string | undefined
}) {
  const l = a.levels
  const price = (value: number) => formatPriceToTick(String(value), tickSize)
  const away = (value: number) => (l ? points(Math.abs(value - l.entry)) : '')
  return (
    <div className="space-y-3 text-sm">
      <p className={`rounded-lg border px-3 py-2 font-medium ${VERDICT_STYLE[a.verdict]}`}>
        {analysisHeadline(a)}
      </p>
      {a.strategy && (
        <p className="text-slate-400">
          Strategy: <span className="font-medium text-slate-100">{a.strategy.name}</span>.{' '}
          {a.strategy.meaning}
        </p>
      )}
      <p className="text-slate-200">{a.reason}</p>
      {a.bigPicture && (
        <p className="flex flex-wrap items-center gap-2 text-xs text-slate-400">
          <BigPictureBadge trend={a.bigPicture.overall} detail={framesLine(a.bigPicture)} />
          <span>{BIG_PICTURE_MEANING[a.bigPicture.overall]}</span>
        </p>
      )}
      {l && (
        <dl className="grid grid-cols-2 gap-2 sm:grid-cols-4">
          <Level label="Entry" value={price(l.entry)} tone="text-sky-300" />
          <Level
            label="Stop-loss"
            value={price(l.stop)}
            note={`${away(l.stop)} points risk`}
            tone="text-rose-300"
          />
          <Level
            label="Target 1"
            value={price(l.target1)}
            note={`+${away(l.target1)} points`}
            tone="text-emerald-300"
          />
          <Level
            label="Final target"
            value={price(l.target3)}
            note={`+${away(l.target3)} points`}
            tone="text-emerald-300"
          />
        </dl>
      )}
      <details className="text-xs text-slate-400">
        <summary className="cursor-pointer text-slate-300">Details</summary>
        <ul className="mt-2 space-y-1">
          <li>
            Style: {STYLE_LABELS[a.style]} on {TIMEFRAME_ADJECTIVES[a.timeframe]} candles
          </li>
          {a.setupReason && <li>What the chart shows: {a.setupReason}</li>}
          {a.ai && (
            <li>
              AI: {a.ai.trade ? 'agrees' : 'holds back'}, conviction {a.ai.conviction} of 5.{' '}
              {a.ai.reasoning}
            </li>
          )}
          {a.ai?.invalidation && a.ai.invalidation !== '-' && (
            <li>Wrong if: {a.ai.invalidation}</li>
          )}
          {a.aiUnavailable && <li>AI not available: {a.aiUnavailable}</li>}
          {l && <li>Reward for the risk: {l.rewardToRisk} to 1</li>}
          <li>Market: {a.regimeReason}</li>
        </ul>
      </details>
    </div>
  )
}

/** One price of the plan. */
function Level({
  label,
  value,
  note,
  tone,
}: {
  label: string
  value: string
  note?: string
  tone: string
}) {
  return (
    <div className="rounded-lg border border-slate-800 bg-slate-950/50 px-3 py-2">
      <dt className="text-xs text-slate-400">{label}</dt>
      <dd className={`font-mono tabular-nums ${tone}`}>{value}</dd>
      {note && <dd className="text-xs text-slate-500">{note}</dd>}
    </div>
  )
}
