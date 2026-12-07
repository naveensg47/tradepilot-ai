import { useQuery } from '@tanstack/react-query'
import { useMemo, type ReactNode } from 'react'
import { Link, useParams } from 'react-router'
import { ApiError } from '../api/http'
import { fetchDecision } from '../api/insightsApi'
import type {
  DecisionDetail,
  IndicatorSnapshot,
  TradePlan,
  TrackerEvent,
} from '../api/insightsTypes'
import type { ChartTimeframe } from '../api/types'
import { CandleChart } from '../components/CandleChart'
import { MarketContextPanel } from '../components/MarketContextPanel'
import { RegimeBadge } from '../components/RegimeBadge'
import { useChartBars } from '../hooks/useChartBars'
import { useInstruments } from '../hooks/useInstruments'
import {
  decisionLevels,
  decisionMarkers,
  directionLabel,
  signalOutcome,
  SKIP_LABELS,
  TRACKER_EVENT_LABELS,
} from '../lib/decisions'
import { formatNumber, formatPriceToTick } from '../lib/format'

/**
 * One decision in full (/insights/:decisionId): what the market looked like (regime, indicators,
 * funding and open interest), what Claude said and why, and for a signal the levels and size that
 * code computed, drawn on the chart. Every number shown here is what the backend stored when it
 * decided, so the page explains the decision as it was made.
 */
export function DecisionDetailPanel() {
  const id = Number(useParams().decisionId)
  const decision = useQuery({
    queryKey: ['insights', 'decision', id],
    queryFn: () => fetchDecision(id),
    enabled: Number.isFinite(id),
  })
  if (decision.isPending) {
    return <Panel>Loading decision…</Panel>
  }
  if (decision.error) {
    const notFound = decision.error instanceof ApiError && decision.error.status === 404
    return (
      <Panel>{notFound ? `Decision #${id} does not exist.` : 'Could not load decision.'}</Panel>
    )
  }
  return <DecisionView detail={decision.data} />
}

/** Bordered panel with padding. */
function Panel({ children }: { children: ReactNode }) {
  return (
    <section className="space-y-5 rounded-xl border border-slate-800 bg-slate-900/60 p-5">
      {children}
    </section>
  )
}

/** The loaded decision. */
function DecisionView({ detail }: { detail: DecisionDetail }) {
  const { summary, judgement, plan, indicators, ai } = detail
  const tickSize = useInstruments()[summary.symbol]?.tickSize
  const price = (value: string | null | undefined) => formatPriceToTick(value, tickSize)
  const closedAt = new Date(Date.parse(summary.candleOpenTime)).toLocaleString()

  return (
    <Panel>
      <header className="space-y-1">
        <div className="flex flex-wrap items-center gap-2">
          <h2 className="text-lg font-semibold">
            #{summary.id} {summary.symbol} ·{' '}
            {summary.outcome === 'SIGNAL'
              ? `${directionLabel(summary.direction)} · Taken`
              : 'Skipped'}
          </h2>
          <RegimeBadge regime={summary.regime} />
        </div>
        <p className="text-sm text-slate-400">
          {summary.timeframe} candle opened {closedAt} · close {price(detail.closePrice)}
          {detail.promptVersion ? ` · prompt ${detail.promptVersion}` : ''}
        </p>
        {detail.regimeReason && (
          <p className="text-sm text-slate-400">Regime: {detail.regimeReason}</p>
        )}
      </header>

      {summary.outcome === 'SKIPPED' && (
        <div className="rounded-lg border border-slate-700 bg-slate-950/60 p-3 text-sm">
          <span className="font-medium">
            {summary.skipReason
              ? (SKIP_LABELS[summary.skipReason] ?? summary.skipReason)
              : 'Skipped'}
          </span>
          {detail.skipDetail && <span className="text-slate-400"> · {detail.skipDetail}</span>}
        </div>
      )}

      {judgement && (
        <section>
          <h3 className="mb-2 font-medium">Why (from Claude)</h3>
          <p className="text-sm text-slate-200">{judgement.reasoning}</p>
          {judgement.keyFactors.length > 0 && (
            <ul className="mt-2 list-disc space-y-1 pl-5 text-sm text-slate-300">
              {judgement.keyFactors.map((factor) => (
                <li key={factor}>{factor}</li>
              ))}
            </ul>
          )}
          <p className="mt-2 text-sm text-slate-400">
            Conviction {judgement.conviction}/5
            {judgement.setupType
              ? ` · ${judgement.setupType.replaceAll('_', ' ').toLowerCase()}`
              : ''}
            {judgement.invalidation ? ` · Invalidation: ${judgement.invalidation}` : ''}
          </p>
        </section>
      )}

      {plan && (
        <section>
          <h3 className="mb-2 font-medium">Levels and size (computed by code, not by the AI)</h3>
          <div className="overflow-x-auto">
            <table className="w-full text-sm">
              <thead className="text-left text-slate-400">
                <tr>
                  {['Entry', 'Stop', 'T1', 'T2', 'T3', 'R:R', 'Size'].map((h) => (
                    <th key={h} className="pr-4 pb-1 font-normal">
                      {h}
                    </th>
                  ))}
                </tr>
              </thead>
              <tbody className="font-mono">
                <tr>
                  <td className="pr-4">{price(plan.entry)}</td>
                  <td className="pr-4 text-rose-300">{price(plan.stop)}</td>
                  <td className="pr-4 text-emerald-300">{price(plan.target1)}</td>
                  <td className="pr-4 text-emerald-300">{price(plan.target2)}</td>
                  <td className="pr-4 text-emerald-300">{price(plan.target3)}</td>
                  <td className="pr-4">1 : {plan.rewardToRisk}</td>
                  <td className="pr-4">{plan.contracts} contracts</td>
                </tr>
              </tbody>
            </table>
          </div>
          <p className="mt-2 text-xs text-slate-400">
            Risk {plan.riskAmount} USD of a {plan.referenceEquity} USD reference account, notional{' '}
            {plan.notional} USD at {plan.leverage}x. Orders are placed from Phase 2c, as one bracket
            order with the stop on the exchange.
          </p>
        </section>
      )}

      {plan && <PaperTrade plan={plan} events={detail.tracker} price={price} />}

      <DecisionChart detail={detail} tickSize={tickSize} />

      <div className="grid gap-4 md:grid-cols-2">
        {indicators && <IndicatorTable snapshot={indicators} />}
        {detail.context ? (
          <MarketContextPanel context={detail.context} />
        ) : (
          <p className="text-sm text-slate-400">No funding or open interest was available.</p>
        )}
      </div>

      {ai && (
        <p className="text-xs text-slate-500">
          {ai.model} · {ai.inputTokens} input and {ai.outputTokens} output tokens ·{' '}
          {(ai.latencyMillis / 1000).toFixed(1)} s
        </p>
      )}
      <p className="text-sm">
        <Link to={`/markets/${summary.symbol}`} className="text-sky-300 hover:underline">
          Open {summary.symbol} chart →
        </Link>
      </p>
    </Panel>
  )
}

/**
 * How the signal played out as a paper trade (ADR-0019): its state and result, how far the price
 * went for and against it, and each step with its time.
 */
function PaperTrade({
  plan,
  events,
  price,
}: {
  plan: TradePlan
  events: readonly TrackerEvent[]
  price: (value: string | null | undefined) => string
}) {
  return (
    <section>
      <h3 className="mb-2 font-medium">Paper trade: {signalOutcome(plan.status, plan.resultR)}</h3>
      {plan.maxFavourableR != null && (
        <p className="mb-2 text-sm text-slate-400">
          Best {plan.maxFavourableR}R in favour, worst {plan.maxAdverseR}R against
          {plan.bestTarget > 0 ? ` · reached target ${plan.bestTarget}` : ''}
        </p>
      )}
      {events.length === 0 ? (
        <p className="text-sm text-slate-400">
          Waiting for the price to reach the entry before the next candle close.
        </p>
      ) : (
        <ol className="space-y-1 text-sm">
          {events.map((e) => (
            <li key={`${e.type}-${e.at}`} className="flex gap-3">
              <span className="w-40 text-slate-400">{new Date(e.at).toLocaleString()}</span>
              <span>{TRACKER_EVENT_LABELS[e.type]}</span>
              <span className="font-mono">{price(e.price)}</span>
              {e.source === 'CANDLE_REPLAY' && (
                <span className="text-xs text-slate-500">rebuilt from candles</span>
              )}
            </li>
          ))}
        </ol>
      )}
    </section>
  )
}

/** Chart of the decision's timeframe with its candle marked and, for a signal, its levels. */
function DecisionChart({ detail, tickSize }: { detail: DecisionDetail; tickSize?: string }) {
  const { summary } = detail
  const timeframe = (summary.timeframe as ChartTimeframe) ?? '1h'
  const { bars } = useChartBars(summary.symbol, timeframe, undefined, 150)
  const markers = useMemo(() => decisionMarkers([summary], timeframe, true), [summary, timeframe])
  const levels = useMemo(() => decisionLevels(summary), [summary])
  return (
    <CandleChart
      bars={bars}
      tickSize={tickSize}
      emas={[20, 50]}
      markers={markers}
      levels={levels}
      resetKey={`${summary.id}`}
      heightClass="h-80"
    />
  )
}

/** The indicator values the decision saw. */
function IndicatorTable({ snapshot: s }: { snapshot: IndicatorSnapshot }) {
  const rows: [string, string][] = [
    [
      'EMA 20 / 50 / 200',
      `${formatNumber(s.ema20)} / ${formatNumber(s.ema50)} / ${formatNumber(s.ema200)}`,
    ],
    ['RSI 14', formatNumber(s.rsi14, 1)],
    ['MACD histogram', formatNumber(s.macdHistogram, 2)],
    [
      'ADX 14 (+DI / -DI)',
      `${formatNumber(s.adx14, 1)} (${formatNumber(s.plusDi14, 1)} / ${formatNumber(s.minusDi14, 1)})`,
    ],
    [
      'ATR 14',
      `${formatNumber(s.atr14)} (${formatNumber(s.atrPct, 2)}%, pct ${formatNumber(s.atrPercentile, 0)})`,
    ],
    [
      'Bollinger width pct / %B',
      `${formatNumber(s.bbWidthPercentile, 0)} / ${formatNumber(s.bbPercentB, 2)}`,
    ],
    ['Volume vs 20-bar average', `${formatNumber(s.volumeRatio, 2)}x`],
    ['Swing high / low', `${formatNumber(s.swingHigh)} / ${formatNumber(s.swingLow)}`],
  ]
  return (
    <section className="rounded-xl border border-slate-800 bg-slate-900/60 p-4">
      <h3 className="mb-3 text-sm font-medium text-slate-400">Indicators at the close</h3>
      <dl className="grid grid-cols-[auto_1fr] gap-x-4 gap-y-1 text-sm">
        {rows.map(([label, value]) => (
          <div key={label} className="contents">
            <dt className="text-slate-400">{label}</dt>
            <dd className="text-right font-mono">{value}</dd>
          </div>
        ))}
      </dl>
    </section>
  )
}
