import { AssetMark } from '../components/AssetMark'
import { ExecutionStrip } from '../components/ExecutionStrip'
import { positionQuote } from '../lib/positionQuote'
import { ForwardDesk } from '../components/ForwardDesk'
import { DecisionReview, Thesis } from '../components/DecisionReview'
import { OpportunityHistory } from '../components/OpportunityHistory'
import { useNow } from '../hooks/useNow'
import { useMutation, useQuery } from '@tanstack/react-query'
import { useMemo, useState } from 'react'
import { Link, useParams } from 'react-router'
import { fetchTrade, fetchTrades } from '../api/autopilotApi'
import { fetchDecision, fetchDecisions, fetchReadyTrades } from '../api/insightsApi'
import { ApiError } from '../api/http'
import { fetchCandleSource, fetchMarketContext, fetchMarketNews } from '../api/marketApi'
import type { ChartTimeframe } from '../api/types'
import { QuoteStrip } from '../components/QuoteStrip'
import { analyseNow } from '../api/signalsApi'
import { AnalyseNowPanel } from '../components/AnalyseNowPanel'
import { BigPictureBadge } from '../components/BigPictureBadge'
import { BuyersSellersMeter } from '../components/BuyersSellersMeter'
import { AiPlanLegend } from '../components/AiPlanLegend'
import { AskAiBox } from '../components/AskAiBox'
import { LevelCallsCard } from '../components/LevelCallsCard'
import { MarketRadarCard } from '../components/MarketRadarCard'
import { CandleChart } from '../components/CandleChart'
import { MyLevelsPanel } from '../components/MyLevelsPanel'
import { useMyLevels } from '../hooks/useMyLevels'
import { addLevel } from '../api/levelsApi'
import { myLevelLines, snapToTick } from '../lib/myLevels'
import { MarketContextPanel } from '../components/MarketContextPanel'
import { NewsPanel } from '../components/NewsPanel'
import { RegimeBadge } from '../components/RegimeBadge'
import { DecisionPill } from '../components/DecisionPill'
import { ReadyTradesPanel } from '../components/ReadyTradesPanel'
import { TimeframeTabs } from '../components/TimeframeTabs'
import { useSharedLivePrices } from '../hooks/useSharedLivePrices'
import { useChartBars } from '../hooks/useChartBars'
import { useChartTimeframe } from '../hooks/useChartTimeframe'
import { useInstruments } from '../hooks/useInstruments'
import { LEVEL_CALLS_POLL_MS, useLevelCalls } from '../hooks/useLevelCalls'
import { chartPlan, nextTrade } from '../lib/aiPlan'
import { suggestedQuestions } from '../lib/askAi'
import { currentCalls } from '../lib/levelCalls'
import {
  bucketStart,
  EMA_LINES,
  TIMEFRAME_SECONDS,
  type ChartLevel,
  type PlanZone,
} from '../lib/candles'
import { decisionLevels, decisionMarkers, plainResult, skipLabel } from '../lib/decisions'
import { formatAge, formatPriceToTick } from '../lib/format'
import { keyLevelLines, readyTradeLines } from '../lib/chartLevels'
import { instrumentName } from '../lib/instruments'
import { framesLine } from '../lib/bigPicture'
import { LiveTradesStrip } from '../components/LiveTradesStrip'
import { liveTradeNotes, liveTradesLevels, liveTradesOn, liveTradeZone } from '../lib/liveTrade'

/** How many candles before the analysed one the green and red plan boxes start. */
const ZONE_LEAD_CANDLES = 12
/** Decisions are made once per candle close, so polling every minute is fresh enough until SSE. */
const DECISION_POLL_MS = 60_000
/** The trade manager moves stops within seconds, so an open trade is refreshed this often. */
const LIVE_TRADE_POLL_MS = 5_000
/** The AI rereads the market every few minutes and may replace its waiting trades. */
const READY_TRADES_POLL_MS = 30_000
/** Candles loaded for the chart: about five days of 15m, so scrolling back has history. */
const CHART_CANDLES = 500

/**
 * Instrument detail (/markets/:symbol): a TradingView-style candle chart (ADR-0017) with a timeframe
 * switch, volume, EMA lines, the AI's decisions marked on their candles and the latest signal's
 * entry, stop and targets drawn as lines; "Analyse now" with the plan shaded on the chart (red stop
 * zone, green target zone, ADR-0029); plus funding and open interest, news and market mood (Phase
 * 3b), and the recent decisions for this instrument. An open trade is drawn live (ADR-0033): entry,
 * the stop the trade manager moves, targets, and notes such as "Stop moved to break-even".
 *
 * Since ADR-0040 the chart also draws the newest key levels (yesterday's high and low, support,
 * resistance, round numbers) and the AI's waiting trades as dashed lines, explained on hover and
 * listed under the chart; the timeframe is remembered and opens on 15m.
 *
 * ADR-0124 draws the AI's plan right of the newest candle: the way it expects price to go from the
 * next support and resistance and the waiting trade nearest to the price, in words below the chart.
 *
 * ADR-0125 adds "Ask the AI" under that plan.
 *
 * R18 (U03, ADR-0112) adds 1m and 3m entry sizes next to the 15m, 1h, 4h and 1D context, and a
 * quote strip with bid, ask, mark, spread, quote age, price and candle source, and a note while
 * the last candle is still forming.
 */
export function InstrumentDetailPage() {
  const symbol = (useParams().symbol ?? '').toUpperCase()
  return <MarketWorkspace key={symbol} symbol={symbol} />
}
function MarketWorkspace({ symbol }: { symbol: string }) {
  const [expanded, setExpanded] = useState(false)
  const [tab, setTab] = useState(0)
  const [inspection, setInspection] = useState<{
    time: number
    frame: Parameters<typeof bucketStart>[1]
  }>()
  const live = useSharedLivePrices()
  const { book } = live
  const tickSize = useInstruments()[symbol]?.tickSize
  const ticker = book[symbol]?.ticker
  const quoteTime = Date.parse(ticker?.timestamp ?? '')
  const [savedTimeframe, setTimeframe] = useChartTimeframe()
  const [unavailable, setUnavailable] = useState<Partial<Record<ChartTimeframe, string>>>({})
  // A size this server refused is shown disabled and the chart falls back to 5m (U03).
  const timeframe: ChartTimeframe = unavailable[savedTimeframe] ? '5m' : savedTimeframe
  const [emas, setEmas] = useState<number[]>([20, 50])
  const [showVolume, setShowVolume] = useState(true)
  const [showSkipped, setShowSkipped] = useState(false)
  const [showLevels, setShowLevels] = useState(true)
  const [showKeyLevels, setShowKeyLevels] = useState(true)
  const [showReady, setShowReady] = useState(true)
  const [showMine, setShowMine] = useState(true)
  const [showPlan, setShowPlan] = useState(true)

  const { bars, loading, error } = useChartBars(symbol, timeframe, ticker, CHART_CANDLES)
  // An older server refuses 1m and 3m with 400: remember that size as unavailable, with the reason
  // on its button (U03: "unavailable 3m disabled with reason"). Adjusted during render, not in an
  // effect, like useChartBars.
  if (error instanceof ApiError && error.status === 400 && !unavailable[timeframe]) {
    setUnavailable({ ...unavailable, [timeframe]: 'This server does not offer this size yet' })
  }
  const candleSource = useQuery({
    queryKey: ['market', 'candle-source'],
    queryFn: fetchCandleSource,
    staleTime: Infinity,
    retry: false,
  })
  const context = useQuery({
    queryKey: ['market', 'context', symbol],
    queryFn: () => fetchMarketContext(symbol),
    refetchInterval: 60_000,
  })
  const news = useQuery({
    queryKey: ['market', 'news', symbol],
    queryFn: () => fetchMarketNews(symbol),
    refetchInterval: 120_000,
  })
  const decisions = useQuery({
    queryKey: ['insights', 'decisions', { symbol }],
    queryFn: () => fetchDecisions({ symbol, limit: 200 }),
    refetchInterval: DECISION_POLL_MS,
  })

  const trades = useQuery({
    queryKey: ['autopilot', 'trades', 'live'],
    queryFn: () => fetchTrades(20),
    refetchInterval: LIVE_TRADE_POLL_MS,
  })
  const tradeClock = useNow(1000)
  const staleTrade =
    trades.isError ||
    (trades.isSuccess &&
      (tradeClock - trades.dataUpdatedAt > 2 * LIVE_TRADE_POLL_MS ||
        trades.dataUpdatedAt > tradeClock + 1000))
  // Every waiting or open trade is drawn (a scalp and a swing can run together, ADR-0114); the
  // newest one gets the shaded boxes and the step notes.
  const liveTrades = useMemo(
    () => (staleTrade ? [] : liveTradesOn(trades.data ?? [], symbol)),
    [trades.data, symbol, staleTrade],
  )
  const liveTrade = liveTrades[0]
  const liveTradeSteps = useQuery({
    queryKey: ['autopilot', 'trade', liveTrade?.id],
    queryFn: () => fetchTrade(liveTrade!.id),
    enabled: liveTrade !== undefined,
    refetchInterval: LIVE_TRADE_POLL_MS,
  })

  const list = useMemo(() => decisions.data ?? [], [decisions.data])
  const latest = list[0]
  // Key levels come with every decision's price-action read; the newest one is current.
  const latestDetail = useQuery({
    queryKey: ['insights', 'decision', latest?.id],
    queryFn: () => fetchDecision(latest!.id),
    enabled: latest !== undefined,
    staleTime: Infinity,
  })
  const readyTrades = useQuery({
    queryKey: ['insights', 'ready-trades', symbol],
    queryFn: () => fetchReadyTrades(symbol),
    refetchInterval: READY_TRADES_POLL_MS,
  })
  const planClock = useNow(5000)
  const plansUnavailable =
    readyTrades.isError ||
    (readyTrades.isSuccess && planClock - readyTrades.dataUpdatedAt > 2 * READY_TRADES_POLL_MS)
  const waiting = useMemo(
    () =>
      plansUnavailable
        ? []
        : (readyTrades.data ?? []).filter((t) => Date.parse(t.expiresAt) > planClock),
    [readyTrades.data, plansUnavailable, planClock],
  )
  const latestSignal = list.find((d) => d.outcome === 'SIGNAL')
  const recentSteps =
    !liveTradeSteps.isError &&
    liveTradeSteps.data?.trade?.id === liveTrade?.id &&
    tradeClock - liveTradeSteps.dataUpdatedAt <= 2 * LIVE_TRADE_POLL_MS &&
    liveTradeSteps.dataUpdatedAt <= tradeClock + 1000
      ? liveTradeSteps.data?.events
      : undefined
  const markers = useMemo(
    () => [
      ...decisionMarkers(list, timeframe, showSkipped),
      ...(liveTrade ? liveTradeNotes(recentSteps ?? [], timeframe) : []),
    ],
    [list, timeframe, showSkipped, liveTrade, recentSteps],
  )
  const analysis = useMutation({
    mutationFn: () => analyseNow(symbol),
    onSuccess: (a) => setTimeframe(a.timeframe),
  })
  const plan = !staleTrade && analysis.data?.levels ? analysis.data : undefined
  const zone = useMemo<PlanZone | null>(
    () =>
      liveTrade
        ? liveTradeZone(liveTrade, timeframe)
        : plan?.levels
          ? {
              // start the boxes a few candles back so they are wide enough to see at a glance
              from:
                bucketStart(Date.parse(plan.candleOpenTime) / 1000, timeframe) -
                ZONE_LEAD_CANDLES * TIMEFRAME_SECONDS[timeframe],
              entry: plan.levels.entry,
              stop: plan.levels.stop,
              target1: plan.levels.target1,
              lastTarget: plan.levels.target3,
            }
          : null,
    [plan, timeframe, liveTrade],
  )
  const tradeLevels = useMemo<ChartLevel[]>(() => {
    if (liveTrades.length > 0) {
      return liveTradesLevels(liveTrades)
    }
    if (plan?.levels) {
      const l = plan.levels
      return [
        { price: l.entry, title: 'Entry', kind: 'entry' },
        { price: l.stop, title: 'Stop-loss', kind: 'stop' },
        { price: l.target1, title: 'TP1', kind: 'target' },
        ...(l.target2 > 0 && l.target2 !== l.target3
          ? [{ price: l.target2, title: 'TP2', kind: 'target' } as const]
          : []),
        { price: l.target3, title: 'TP3', kind: 'target' },
      ]
    }
    return !staleTrade && showLevels && latestSignal ? decisionLevels(latestSignal) : []
  }, [plan, showLevels, latestSignal, liveTrades, staleTrade])
  const priceAction = latestDetail.data?.priceAction
  const myLevels = useMyLevels(symbol)
  const [picking, setPicking] = useState(false)
  const pickLevel = useMutation({
    mutationFn: (price: number) => addLevel(symbol, snapToTick(price, tickSize)),
    onSettled: () => {
      setPicking(false)
      return myLevels.refetch()
    },
  })
  const levels = useMemo<ChartLevel[]>(
    () => [
      ...(showMine ? myLevelLines(myLevels.data ?? []) : []),
      ...tradeLevels,
      ...(showKeyLevels ? keyLevelLines(priceAction) : []),
      ...(showReady ? readyTradeLines(waiting, (p) => formatPriceToTick(p, tickSize)) : []),
    ],
    [
      showMine,
      myLevels.data,
      tradeLevels,
      showKeyLevels,
      priceAction,
      showReady,
      waiting,
      tickSize,
    ],
  )
  // The AI's plan (ADR-0124): old calls are hidden like old waiting trades, never drawn as current.
  const levelCalls = useLevelCalls(symbol)
  const callsUnavailable =
    levelCalls.isError ||
    (levelCalls.isSuccess && planClock - levelCalls.dataUpdatedAt > 2 * LEVEL_CALLS_POLL_MS)
  const openCalls = useMemo(
    () => (levelCalls.data && !callsUnavailable ? currentCalls(levelCalls.data) : []),
    [levelCalls.data, callsUnavailable],
  )
  const priceNow = bars.at(-1)?.close
  const upNext = useMemo(
    () => (showReady && priceNow !== undefined ? nextTrade(waiting, priceNow) : undefined),
    [showReady, waiting, priceNow],
  )
  // An open trade or an "Analyse now" plan already shades the chart; a second box would mix them up.
  const aiPlan = useMemo(
    () => (showPlan ? chartPlan(openCalls, zone ? undefined : upNext, priceNow) : null),
    [showPlan, openCalls, upNext, zone, priceNow],
  )
  const analysisError = analysis.error
    ? analysis.error instanceof ApiError && analysis.error.detail
      ? analysis.error.detail
      : 'Could not analyse right now. Try again in a minute.'
    : null

  /** Adds or removes one EMA period. */
  const toggleEma = (period: number) =>
    setEmas((current) =>
      current.includes(period) ? current.filter((p) => p !== period) : [...current, period],
    )

  return (
    <div
      className="space-y-4 market-detail"
      onKeyDown={(e) => {
        if (e.key === 'Escape' && expanded) setExpanded(false)
      }}
    >
      <div className="workspace-title instrument-heading">
        <div>
          <p className="text-sm text-slate-400">
            <Link to="/markets" className="hover:underline">
              Markets
            </Link>{' '}
            › {instrumentName(symbol) ?? symbol}
          </p>
          <div className="mt-1 flex items-center gap-3">
            <AssetMark symbol={symbol} />
            <h1>{symbol}</h1>
          </div>
        </div>
        <div className="flex min-w-0 flex-wrap items-center gap-3">
          <div className="text-right">
            <span className="quote-number" data-testid="detail-price">
              {formatPriceToTick(ticker?.lastPrice ?? lastClose(bars), tickSize)}
            </span>
            <p className="text-xs text-slate-400">
              {ticker?.lastPrice == null
                ? 'Candle close'
                : ticker.stale ||
                    !Number.isFinite(quoteTime) ||
                    tradeClock - quoteTime > 15000 ||
                    quoteTime > tradeClock + 1000 ||
                    live.connection !== 'open' ||
                    live.status?.state !== 'CONNECTED'
                  ? 'Last quote · verify feed'
                  : 'Quote · ' + formatAge(ticker.timestamp, tradeClock)}
            </p>
          </div>
          {latest && <RegimeBadge regime={latest.regime} />}
          <BigPictureBadge
            trend={analysis.data?.bigPicture?.overall ?? latest?.bigPicture}
            detail={
              analysis.data?.bigPicture
                ? framesLine(analysis.data.bigPicture)
                : latest?.bigPictureDetail
            }
          />
        </div>
      </div>

      {staleTrade && (
        <p role="alert" className="text-sm text-amber-300">
          Position update unavailable · trade overlays hidden. Verify on Delta.
        </p>
      )}
      <LiveTradesStrip trades={liveTrades} tickSize={tickSize} now={tradeClock} />

      <div className={'chart-layout ' + (expanded ? 'full-chart' : '')}>
        <section className="min-w-0 overflow-hidden surface">
          <div className="flex flex-wrap items-center justify-between gap-3 border-b border-slate-800 px-3 py-2">
            <TimeframeTabs value={timeframe} onChange={setTimeframe} unavailable={unavailable} />
            <button
              type="button"
              className="desk-link"
              aria-pressed={expanded}
              onClick={() => setExpanded(!expanded)}
            >
              {expanded ? 'Restore split view' : 'Expand chart'}
            </button>
          </div>
          <QuoteStrip
            ticker={ticker}
            feedUp={live.connection === 'open' && live.status?.state === 'CONNECTED'}
            tickSize={tickSize}
            bars={bars}
            timeframe={timeframe}
            candleSource={candleSource.data}
            now={tradeClock}
          />
          <div className="chart-tools">
            <div
              role="group"
              aria-label="Chart layers"
              className="flex flex-wrap items-center gap-1.5 text-xs"
            >
              {EMA_LINES.map((line) => (
                <Chip
                  key={line.period}
                  label={`EMA ${line.period}`}
                  colour={line.color}
                  checked={emas.includes(line.period)}
                  onChange={() => toggleEma(line.period)}
                />
              ))}
              <Chip label="AI plan" checked={showPlan} onChange={setShowPlan} />
              <Chip label="Your levels" checked={showMine} onChange={setShowMine} />
              <Chip label="Key levels" checked={showKeyLevels} onChange={setShowKeyLevels} />
              <Chip label="Waiting trades" checked={showReady} onChange={setShowReady} />
              <Chip label="Latest signal" checked={showLevels} onChange={setShowLevels} />
              <Chip label="Skipped candles" checked={showSkipped} onChange={setShowSkipped} />
              <Chip label="Volume" checked={showVolume} onChange={setShowVolume} />
            </div>
          </div>
          {error && (
            <p className="px-3 pt-2 text-sm text-rose-300">
              Could not load candles: {error.message}
            </p>
          )}
          {loading && <p className="px-3 pt-2 text-sm text-slate-400">Loading candles…</p>}
          {liveTrade && (
            <ExecutionStrip
              trade={liveTrade}
              tick={tickSize}
              last={positionQuote(live, symbol, tradeClock, liveTrade.openedAt)}
            />
          )}
          <div className="p-2">
            <CandleChart
              heightClass={expanded ? 'h-[72vh]' : undefined}
              onInspect={(time) => {
                setInspection({ time, frame: timeframe })
                setTab(2)
                document
                  .getElementById('opportunity-workspace')
                  ?.scrollIntoView?.({ block: 'nearest' })
              }}
              bars={bars}
              tickSize={tickSize}
              emas={emas}
              showVolume={showVolume}
              markers={markers}
              levels={levels}
              zone={zone}
              plan={aiPlan}
              title={`${instrumentName(symbol) ?? symbol} · ${timeframe === '1d' ? '1D' : timeframe}`}
              resetKey={`${symbol}:${timeframe}`}
              onPickPrice={picking ? (price) => pickLevel.mutate(price) : undefined}
            />
          </div>
          {showPlan && (
            <AiPlanLegend
              calls={openCalls}
              record={levelCalls.data}
              trade={upNext}
              moreTrades={waiting.length - 1}
              price={priceNow}
              tickSize={tickSize}
              unavailable={callsUnavailable || (showReady && plansUnavailable)}
              loading={levelCalls.isPending || readyTrades.isPending}
            />
          )}
          <AskAiBox
            symbol={symbol}
            tickSize={tickSize}
            suggestions={suggestedQuestions(liveTrade?.status === 'OPEN', upNext, openCalls, (p) =>
              formatPriceToTick(p, tickSize),
            )}
          />
          <p className="border-t border-slate-800 px-3 py-2 text-xs text-slate-400">
            Select a candle to compare decisions by opening time, or use Compare.
          </p>
          <MyLevelsPanel symbol={symbol} picking={picking} onPickingChange={setPicking} />
        </section>

        <aside
          id="opportunity-workspace"
          aria-label="Opportunity workspace"
          className="chart-inspector min-w-0 space-y-3"
        >
          <div className="inspector-tabs segments text-sm">
            {['Live watch', 'Plan history', 'Compare', 'Evidence'].map((title, index) => (
              <button
                type="button"
                key={title}
                aria-pressed={tab === index}
                className="flex-1 rounded py-2 text-xs text-slate-400 aria-pressed:bg-slate-800 aria-pressed:text-cyan-200"
                onClick={() => setTab(index)}
              >
                {title}
              </button>
            ))}
          </div>
          {tab === 3 ? (
            <ForwardDesk symbol={symbol} />
          ) : tab === 2 ? (
            <DecisionReview
              key={String(inspection?.time) + inspection?.frame + String(list.length > 0)}
              list={list}
              time={inspection?.time}
              matching={
                inspection
                  ? list.filter(
                      (d) =>
                        bucketStart(Date.parse(d.candleOpenTime) / 1000, inspection.frame) ===
                        inspection.time,
                    )
                  : []
              }
            />
          ) : tab === 1 ? (
            <OpportunityHistory symbol={symbol} tick={tickSize} />
          ) : (
            <>
              {liveTrade && (
                <div className="space-y-2">
                  <h3 className="text-sm font-semibold">Why this trade was taken</h3>
                  <Thesis
                    id={liveTrade.decisionId}
                    current={decisions.error ? undefined : latest}
                  />
                </div>
              )}
              <ForwardDesk symbol={symbol} compact />
              {latest && !decisions.error && (
                <Link
                  className="block rounded-lg border border-slate-800 bg-slate-900 p-3 text-sm hover:border-sky-600"
                  to={`/insights/${latest.id}`}
                >
                  <span className="flex flex-wrap justify-between gap-2 text-xs text-sky-300">
                    Latest AI decision · {latest.outcome === 'SIGNAL' ? 'trade idea' : 'no trade'}
                    <span>{formatAge(latest.decidedAt, planClock)}</span>
                  </span>
                  <span className="mt-1 line-clamp-3 text-slate-200">
                    {latest.aiSummary || latest.headline || latest.skipReason || 'View decision'}
                  </span>
                </Link>
              )}
              {showReady && plansUnavailable && (
                <p role="alert" className="text-sm text-amber-300">
                  Waiting plans unavailable. Trigger lines hidden.
                </p>
              )}
              {showReady && !plansUnavailable && readyTrades.isSuccess && (
                <p className="text-xs text-slate-400">
                  Trades waiting for their price · {waiting.length}
                </p>
              )}
              {!showReady && (
                <p className="text-xs text-slate-400">Waiting plans hidden by chart settings</p>
              )}
              {showReady && <ReadyTradesPanel trades={waiting} tickSize={tickSize} />}
              <MarketRadarCard symbol={symbol} />
            </>
          )}
        </aside>
      </div>
      <LevelCallsCard symbol={symbol} tickSize={tickSize} />
      <BuyersSellersMeter symbol={symbol} />
      <AnalyseNowPanel
        analysis={analysis.data}
        pending={analysis.isPending}
        error={analysisError}
        tickSize={tickSize}
        onAnalyse={() => analysis.mutate()}
      />

      <div className="grid gap-4 lg:grid-cols-[1fr_2fr]">
        <div className="space-y-4">
          <MarketContextPanel context={context.data} />
          <NewsPanel news={news.data} loading={news.isPending} />
        </div>
        <section className="surface p-4">
          <h2 className="mb-3 card-title">Recent AI decisions</h2>
          {decisions.error && <p className="text-sm text-rose-300">Could not load decisions.</p>}
          {!decisions.error && list.length === 0 && (
            <p className="text-sm text-slate-400">
              No decisions yet. One is made at every candle close of this market's style.
            </p>
          )}
          <ul className="divide-y divide-slate-800">
            {list.slice(0, 8).map((d) => (
              <li key={d.id}>
                <Link
                  to={`/insights/${d.id}`}
                  className="flex items-center justify-between gap-3 py-2 text-sm hover:bg-slate-800/50"
                >
                  <span className="flex items-center gap-2">
                    <DecisionPill decision={d} />
                    <span className="text-slate-400">
                      {d.outcome === 'SIGNAL'
                        ? plainResult(d.signalStatus, d.resultUsd)?.text
                        : d.skipReason && skipLabel(d)}
                    </span>
                  </span>
                  <span className="text-slate-400">{formatAge(d.decidedAt)}</span>
                </Link>
              </li>
            ))}
          </ul>
        </section>
      </div>
    </div>
  )
}

/** Close of the newest candle as text, shown while no live price has arrived. */
function lastClose(bars: readonly { close: number }[]): string | undefined {
  const last = bars.at(-1)
  return last ? String(last.close) : undefined
}

/**
 * A chart layer switch drawn as a pill, like the indicator chips on TradingView. It is a checkbox
 * underneath, so keyboards and screen readers treat it as one.
 */
function Chip({
  label,
  checked,
  onChange,
  colour,
}: {
  label: string
  checked: boolean
  onChange: (value: boolean) => void
  /** Colour of the dot, for lines such as EMAs. */
  colour?: string
}) {
  return (
    <label
      className={`layer-switch flex cursor-pointer items-center gap-1.5 rounded-md border px-2.5 py-1 select-none ${
        checked
          ? 'border-slate-600 bg-slate-800 text-slate-100'
          : 'border-slate-800 text-slate-500 hover:text-slate-300'
      }`}
    >
      <input
        type="checkbox"
        className="sr-only"
        checked={checked}
        onChange={(e) => onChange(e.target.checked)}
      />
      {colour && (
        <span
          aria-hidden
          className="h-2 w-2 rounded-full"
          style={{ backgroundColor: checked ? colour : '#475569' }}
        />
      )}
      {label}
    </label>
  )
}
