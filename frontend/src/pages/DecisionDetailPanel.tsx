import { useQuery } from '@tanstack/react-query'
import { useCallback, useMemo, type ReactNode } from 'react'
import { Link, useParams } from 'react-router'
import { durationText } from '../lib/decisionTiming'
import { ApiError } from '../api/http'
import { fetchDecision } from '../api/insightsApi'
import { NO_TRADE_KIND_LABEL, NO_TRADE_KIND_TEXT, noTradeKind } from '../lib/decisionFilters'
import { requestEvidence, notTradedLine, paperLine } from '../lib/decisionResult'
import { isRunning, tradeHeadline, tradePath, tradeResult } from '../lib/trades'
import { isRealMoney } from '../lib/venue'
import type {
  DecisionDetail,
  DecisionSummary,
  IndicatorSnapshot,
  TradePlan,
  TrackerEvent,
} from '../api/insightsTypes'
import type { ChartTimeframe } from '../api/types'
import { CandleChart } from '../components/CandleChart'
import { ChecklistPanel } from '../components/ChecklistPanel'
import { MarketContextPanel } from '../components/MarketContextPanel'
import { NewsPanel } from '../components/NewsPanel'
import { BigPictureBadge } from '../components/BigPictureBadge'
import { RealMoneyBadge } from '../components/RealMoneyBadge'
import { RegimeBadge } from '../components/RegimeBadge'
import { useChartBars } from '../hooks/useChartBars'
import { useInstruments } from '../hooks/useInstruments'
import { CallFeedbackButtons } from '../components/CallFeedbackButtons'
import { DecisionPill } from '../components/DecisionPill'
import { StrategyLine } from '../components/StrategyLine'
import { TradeOpinionNote } from '../components/TradeOpinionNote'
import {
  assetName,
  confidenceLabel,
  decisionLevels,
  decisionMarkers,
  directionLabel,
  formatUsd,
  plainHeadline,
  RESULT_TONE_CLASS,
  signalOutcome,
  TRACKER_EVENT_LABELS,
  type ResultTone,
  formatR,
} from '../lib/decisions'
import { formatWhen, formatNumber, formatPriceToTick } from '../lib/format'
import { bucketStart } from '../lib/candles'
import { callEndTime, callWindow, stepMarkers } from '../lib/callReplay'

/** How often a read whose own trade is still running is loaded again. */
const RUNNING_POLL_MS = 30_000

/**
 * One decision in full (/insights/:decisionId). The top reads like a note from a trading friend:
 * buy, sell or no trade, the three prices that matter, one plain sentence of why and the result in
 * money. Everything technical (regime, Claude's full reasoning, R multiples, indicators, funding
 * and open interest) sits under "Details for learning" (ADR-0020). Every number is what the backend
 * stored when it decided, so the page explains the decision as it was made.
 *
 * R18 (U06) adds: what kind of no-trade it was (a technical problem is never shown as the AI
 * saying no), what your own account did with the read, how the read was made (candle, model,
 * instructions version, answer time) outside the details, and the practice tracker labelled as
 * "if followed exactly", apart from your account's real result.
 */
export function DecisionDetailPanel() {
  const id = Number(useParams().decisionId)
  const decision = useQuery({
    queryKey: ['insights', 'decision', id],
    queryFn: () => fetchDecision(id),
    enabled: Number.isFinite(id),
    // While your own trade runs, keep looking so its closing price appears by itself.
    refetchInterval: (q) => {
      const trade = q.state.data?.summary.trade
      return trade && isRunning(trade) ? RUNNING_POLL_MS : false
    },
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
  return <section className="space-y-5 surface p-5">{children}</section>
}

/** The loaded decision: the plain story first, every technical number under Details. */
function DecisionView({ detail }: { detail: DecisionDetail }) {
  const { summary, judgement, plan } = detail
  const tickSize = useInstruments()[summary.symbol]?.tickSize
  const price = useCallback(
    (value: string | null | undefined) => formatPriceToTick(value, tickSize),
    [tickSize],
  )
  const decidedAt = formatWhen(Date.parse(summary.decidedAt))
  const result = paperLine(summary, price)
  const confidence = confidenceLabel(judgement?.conviction ?? null)

  return (
    <Panel>
      <header className="space-y-1">
        <div className="flex flex-wrap items-center gap-2">
          <h2 className="text-lg font-semibold">{assetName(summary.symbol)}</h2>
          <DecisionPill decision={summary} />
        </div>
        <p className="text-sm text-slate-400">Decided {decidedAt}</p>
      </header>

      <NoTradeBanner skipReason={summary.skipReason} />

      <section aria-label="In short" className="space-y-2">
        <p className="text-base text-slate-100">{plainHeadline(summary, price)}</p>
        {judgement?.summary && <p className="text-sm text-slate-300">{judgement.summary}</p>}
        <StrategyLine strategy={summary.strategy} explain />
        {summary.outcome === 'SIGNAL' && (
          <TradeOpinionNote decisionId={summary.id} strategy={summary.strategy} />
        )}
        {summary.outcome === 'SIGNAL' && confidence && (
          <p className="text-sm text-slate-400">AI confidence: {confidence}</p>
        )}
      </section>

      {summary.outcome === 'SIGNAL' && <AccountSection summary={summary} price={price} />}

      <HowMade detail={detail} />

      <section
        aria-label="Your view"
        className="rounded-lg border border-slate-800 bg-slate-950/40 p-3"
      >
        <CallFeedbackButtons decisionId={summary.id} withNote />
        <p className="mt-2 text-xs text-slate-500">
          Your rating and note are private to your sign-in.
        </p>
      </section>

      {plan && (
        <section aria-label="Trade plan" className="space-y-2">
          <dl className="grid grid-cols-3 gap-3 text-sm">
            <PlainLevel label="Get in at" value={price(plan.entry)} />
            <PlainLevel label="Stop-loss (cut the loss)" value={price(plan.stop)} tone="loss" />
            <PlainLevel
              label="Take profit"
              value={`${price(plan.target1)} – ${price(plan.target3)}`}
              tone="gain"
            />
          </dl>
          <p className="text-sm text-slate-400">
            Risks {formatUsd(Number(plan.riskAmount))} of a{' '}
            {formatUsd(Number(plan.referenceEquity))} practice account.
          </p>
          {result && (
            <p className={`text-sm font-medium ${RESULT_TONE_CLASS[result.tone]}`}>{result.text}</p>
          )}
        </section>
      )}

      {detail.checklist && <ChecklistPanel checklist={detail.checklist} />}

      {summary.outcome === 'SIGNAL' && plan && (
        <CallReplay detail={detail} tickSize={tickSize} price={price} />
      )}

      {detail.news && <NewsPanel news={detail.news} title="What the AI read" live={false} />}

      <details className="group rounded-lg border border-slate-800 bg-slate-950/40 p-3">
        <summary className="cursor-pointer text-sm font-medium text-slate-300">
          Details for learning: AI reasoning, indicators and exact numbers
        </summary>
        <div className="mt-4 space-y-5">
          <TechnicalDetails detail={detail} price={price} />
        </div>
      </details>

      <p className="text-sm">
        <Link to={`/markets/${summary.symbol}`} className="text-sky-300 hover:underline">
          Open {assetName(summary.symbol)} chart →
        </Link>
      </p>
    </Panel>
  )
}

/**
 * The kind of no-trade, as a banner (U06): a technical problem in amber with "not the AI saying
 * no", the AI's own no, or a rule in code. Nothing for a trade.
 */
function NoTradeBanner({ skipReason }: { skipReason: string | null }) {
  const kind = noTradeKind(skipReason)
  if (!kind) return null
  const technical = kind === 'TECHNICAL'
  return (
    <section
      aria-label="Why no trade"
      className={`rounded-lg border p-3 text-sm ${
        technical
          ? 'border-amber-500/50 bg-amber-500/10 text-amber-100'
          : 'border-slate-700 bg-slate-950/40 text-slate-300'
      }`}
    >
      <p className="font-medium">{NO_TRADE_KIND_LABEL[kind]}</p>
      <p>{NO_TRADE_KIND_TEXT[kind]}</p>
    </section>
  )
}

/**
 * What the trader's own account did with a trade idea (U06 "account verdict"): the real trade with
 * the prices it got in and closed at, its result and a link, or why it was not traded. The prices come from
 * Delta's fills, so they can differ from the idea's prices and from its ending on paper.
 */
function AccountSection({
  summary,
  price,
}: {
  summary: DecisionSummary
  price: (value: string | null | undefined) => string
}) {
  const { trade } = summary
  const direction = summary.direction ?? 'LONG'
  const result = trade ? tradeResult(trade) : null
  const notTraded = notTradedLine(summary)
  return (
    <section aria-label="Your account" className="space-y-2 text-sm">
      <h3 className="font-medium">Your account</h3>
      {trade && result ? (
        <>
          <p className="flex flex-wrap items-center gap-2 text-slate-200">
            <span>
              The autopilot placed a real order:{' '}
              {tradeHeadline({ ...trade, symbol: summary.symbol, direction })}.{' '}
              <Link to={tradePath(trade.id)} className="text-sky-300 hover:underline">
                Open the trade
              </Link>
            </span>
            <RealMoneyBadge venue={trade.venue} />
          </p>
          {trade.filledContracts > 0 && (
            <dl className="grid grid-cols-2 gap-3">
              <PlainLevel label="Got in at" value={price(trade.entryPrice)} />
              <PlainLevel
                label={trade.closedAt ? `Closed at (${formatWhen(trade.closedAt)})` : 'Closed at'}
                value={
                  trade.status !== 'CLOSED'
                    ? 'Still open'
                    : trade.exitPrice == null
                      ? 'Not known'
                      : price(trade.exitPrice)
                }
                tone={result.tone}
              />
            </dl>
          )}
          <p className={`font-medium ${RESULT_TONE_CLASS[result.tone]}`}>{result.text}</p>
          {trade.filledContracts > 0 && !isRealMoney(trade.venue) && (
            <p className="text-xs text-slate-500">
              Prices from Delta's test account, which can differ from the idea's prices.
            </p>
          )}
        </>
      ) : (
        <p className="text-slate-400">
          {notTraded ?? 'No order on your account from this idea'}.{' '}
          <Link to="/autopilot/ideas" className="text-sky-300 hover:underline">
            See all ideas and what your rules said
          </Link>
        </p>
      )}
    </section>
  )
}

/**
 * How the read was made, in one plain line outside the details (U06): its number, the candle it
 * read, whether the AI was asked, the model, how long it took and the instructions version.
 */
function HowMade({ detail }: { detail: DecisionDetail }) {
  const { summary, ai, promptVersion } = detail
  const candle = new Date(Date.parse(summary.candleOpenTime)).toLocaleTimeString([], {
    hour: '2-digit',
    minute: '2-digit',
  })
  const took =
    ai && Number.isSafeInteger(ai.latencyMillis) && ai.latencyMillis > 0
      ? durationText(ai.latencyMillis)
      : null
  return (
    <p aria-label="How this read was made" className="text-xs text-slate-500">
      Read #{summary.id} · {summary.timeframe} candle of {candle} · {requestEvidence(detail)}
      {ai ? ` · ${ai.model} · took ${took ?? 'unknown time'}` : ''}
      {ai || promptVersion ? ` · instructions ${promptVersion ?? 'not recorded'}` : ''}
    </p>
  )
}

/** One of the three plan numbers: get in, stop-loss, take profit. */
function PlainLevel({
  label,
  value,
  tone = 'neutral',
}: {
  label: string
  value: string
  tone?: ResultTone
}) {
  return (
    <div className="rounded-lg border border-slate-800 bg-slate-950/60 p-2">
      <dt className="text-xs text-slate-400">{label}</dt>
      <dd className={`font-mono ${RESULT_TONE_CLASS[tone]}`}>{value}</dd>
    </div>
  )
}

/**
 * The full technical record, unchanged from Phase 2a: regime, Claude's reasoning and key factors,
 * the code-computed plan with R multiples and size, the paper-trade steps, indicators, funding and
 * open interest, and the AI call. Hidden by default; there for learning and auditing.
 */
function TechnicalDetails({
  detail,
  price,
}: {
  detail: DecisionDetail
  price: (value: string | null | undefined) => string
}) {
  const { summary, judgement, plan, indicators, ai } = detail
  const closedAt = formatWhen(Date.parse(summary.candleOpenTime))
  return (
    <>
      <section className="space-y-1 text-sm text-slate-400">
        <p className="flex flex-wrap items-center gap-2">
          <span className="text-slate-200">
            #{summary.id} {summary.symbol} ·{' '}
            {summary.outcome === 'SIGNAL'
              ? `${directionLabel(summary.direction)} · Taken`
              : `Skipped (${summary.skipReason ?? 'unknown'})`}
          </span>
          <RegimeBadge regime={summary.regime} />
          <BigPictureBadge trend={summary.bigPicture} detail={summary.bigPictureDetail} />
        </p>
        <p>
          {summary.timeframe} candle opened {closedAt} · close {price(detail.closePrice)}
          {detail.promptVersion ? ` · prompt ${detail.promptVersion}` : ''}
        </p>
        {summary.regime && (
          <p>
            Regime {summary.regime}
            {detail.regimeReason ? `: ${detail.regimeReason}` : ''}
          </p>
        )}
        {detail.skipDetail && <p>Skip detail: {detail.skipDetail}</p>}
      </section>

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
          {Number.isSafeInteger(ai.latencyMillis) && ai.latencyMillis > 0
            ? durationText(ai.latencyMillis)
            : 'Timing unavailable'}
        </p>
      )}
    </>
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
      <h3 className="mb-1 font-medium">
        If followed exactly (practice tracker): {signalOutcome(plan.status, plan.resultR)}
      </h3>
      <p className="mb-2 text-xs text-slate-500">
        A what-if on paper, not your account's result. Your real trade is under Your account.
      </p>
      {plan.maxFavourableR != null && (
        <p className="mb-2 text-sm text-slate-400">
          Best {formatR(plan.maxFavourableR)} in favour, worst{' '}
          {plan.maxAdverseR == null ? '-' : formatR(plan.maxAdverseR)} against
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
              <span className="w-40 text-slate-400">{formatWhen(e.at)}</span>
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

/**
 * "How this call played out": only for a buy or sell call. The chart is cut to the call's own
 * story, from a little before the decision candle to just after it ended (or now while it runs),
 * with the entry, stop and targets drawn and each step marked where it happened. A "no trade" read
 * gets no chart, because the market chart one click away says more.
 */
function CallReplay({
  detail,
  tickSize,
  price,
}: {
  detail: DecisionDetail
  tickSize?: string
  price: (value: string | null | undefined) => string
}) {
  const { summary } = detail
  const timeframe = (summary.timeframe as ChartTimeframe) ?? '15m'
  const { bars } = useChartBars(summary.symbol, timeframe, undefined, 500)
  const fromSec = bucketStart(Date.parse(summary.candleOpenTime) / 1000, timeframe)
  const endSec = callEndTime(detail.tracker)
  const story = useMemo(() => callWindow(bars, fromSec, endSec), [bars, fromSec, endSec])
  const markers = useMemo(
    () => [
      ...decisionMarkers([summary], timeframe, true),
      ...stepMarkers(detail.tracker, timeframe, (p) => price(p)),
    ],
    [summary, timeframe, detail.tracker, price],
  )
  const levels = useMemo(() => decisionLevels(summary), [summary])
  return (
    <section aria-label="How this call played out" className="space-y-2">
      <h3 className="text-sm font-medium text-slate-300">
        How this call played out
        <span className="ml-2 font-normal text-slate-500">
          {endSec == null ? 'still running' : 'from the call to its end'}
        </span>
      </h3>
      {story ? (
        <CandleChart
          bars={story}
          tickSize={tickSize}
          markers={markers}
          levels={levels}
          showVolume={false}
          resetKey={`${summary.id}-${story.length > 0 ? story[0].time : 0}`}
          visibleBars={story.length}
          heightClass="h-72"
        />
      ) : (
        <p className="text-sm text-slate-400">This call is older than the loaded chart history.</p>
      )}
    </section>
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
    <section className="surface p-4">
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
