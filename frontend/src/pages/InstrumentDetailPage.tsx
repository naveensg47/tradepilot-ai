import { useMutation, useQuery } from '@tanstack/react-query'
import { useMemo, useState } from 'react'
import { Link, useParams } from 'react-router'
import { fetchTrade, fetchTrades } from '../api/autopilotApi'
import { fetchDecisions } from '../api/insightsApi'
import { ApiError } from '../api/http'
import { fetchMarketContext, fetchMarketNews } from '../api/marketApi'
import { analyseNow } from '../api/signalsApi'
import type { ChartTimeframe } from '../api/types'
import { AnalyseNowPanel } from '../components/AnalyseNowPanel'
import { BigPictureBadge } from '../components/BigPictureBadge'
import { CandleChart } from '../components/CandleChart'
import { MarketContextPanel } from '../components/MarketContextPanel'
import { NewsPanel } from '../components/NewsPanel'
import { RegimeBadge } from '../components/RegimeBadge'
import { DecisionPill } from '../components/DecisionPill'
import { TimeframeTabs } from '../components/TimeframeTabs'
import { useSharedLivePrices } from '../hooks/useSharedLivePrices'
import { useChartBars } from '../hooks/useChartBars'
import { useInstruments } from '../hooks/useInstruments'
import {
  bucketStart,
  EMA_LINES,
  TIMEFRAME_SECONDS,
  type ChartLevel,
  type PlanZone,
} from '../lib/candles'
import { decisionLevels, decisionMarkers, plainResult, skipLabel } from '../lib/decisions'
import { formatAge, formatPriceToTick } from '../lib/format'
import { instrumentName } from '../lib/instruments'
import { framesLine } from '../lib/bigPicture'
import { liveTradeLevels, liveTradeNotes, liveTradeOn, liveTradeZone } from '../lib/liveTrade'
import { planLine, tradeHeadline } from '../lib/trades'

/** How many candles before the analysed one the green and red plan boxes start. */
const ZONE_LEAD_CANDLES = 12
/** Decisions are made once per candle close, so polling every minute is fresh enough until SSE. */
const DECISION_POLL_MS = 60_000
/** The trade manager moves stops within seconds, so an open trade is refreshed this often. */
const LIVE_TRADE_POLL_MS = 5_000

/**
 * Instrument detail (/markets/:symbol): a TradingView-style candle chart (ADR-0017) with a timeframe
 * switch, volume, EMA lines, the AI's decisions marked on their candles and the latest signal's
 * entry, stop and targets drawn as lines; "Analyse now" with the plan shaded on the chart (red stop
 * zone, green target zone, ADR-0029); plus funding and open interest, news and market mood (Phase
 * 3b), and the recent decisions for this instrument. An open trade is drawn live (ADR-0033): entry,
 * the stop the trade manager moves, targets, and notes such as "Stop moved to break-even".
 */
export function InstrumentDetailPage() {
  const symbol = (useParams().symbol ?? '').toUpperCase()
  const { book } = useSharedLivePrices()
  const tickSize = useInstruments()[symbol]?.tickSize
  const ticker = book[symbol]?.ticker
  const [timeframe, setTimeframe] = useState<ChartTimeframe>('1h')
  const [emas, setEmas] = useState<number[]>([20, 50])
  const [showVolume, setShowVolume] = useState(true)
  const [showSkipped, setShowSkipped] = useState(false)
  const [showLevels, setShowLevels] = useState(true)

  const { bars, loading, error } = useChartBars(symbol, timeframe, ticker)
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
  const liveTrade = useMemo(() => liveTradeOn(trades.data ?? [], symbol), [trades.data, symbol])
  const liveTradeSteps = useQuery({
    queryKey: ['autopilot', 'trade', liveTrade?.id],
    queryFn: () => fetchTrade(liveTrade!.id),
    enabled: liveTrade !== undefined,
    refetchInterval: LIVE_TRADE_POLL_MS,
  })

  const list = useMemo(() => decisions.data ?? [], [decisions.data])
  const latest = list[0]
  const latestSignal = list.find((d) => d.outcome === 'SIGNAL')
  const markers = useMemo(
    () => [
      ...decisionMarkers(list, timeframe, showSkipped),
      ...(liveTrade ? liveTradeNotes(liveTradeSteps.data?.events ?? [], timeframe) : []),
    ],
    [list, timeframe, showSkipped, liveTrade, liveTradeSteps.data],
  )
  const analysis = useMutation({
    mutationFn: () => analyseNow(symbol),
    onSuccess: (a) => setTimeframe(a.timeframe),
  })
  const plan = analysis.data?.levels ? analysis.data : undefined
  const zone = useMemo<PlanZone | null>(
    () =>
      liveTrade && !plan?.levels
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
  const levels = useMemo<ChartLevel[]>(() => {
    if (liveTrade) {
      return liveTradeLevels(liveTrade)
    }
    if (plan?.levels) {
      return [
        { price: plan.levels.entry, title: 'Entry', kind: 'entry' },
        { price: plan.levels.stop, title: 'Stop-loss', kind: 'stop' },
        { price: plan.levels.target1, title: 'Target 1', kind: 'target' },
        { price: plan.levels.target3, title: 'Final target', kind: 'target' },
      ]
    }
    return showLevels && latestSignal ? decisionLevels(latestSignal) : []
  }, [plan, showLevels, latestSignal, liveTrade])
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
    <div className="space-y-4">
      <div className="flex flex-wrap items-end justify-between gap-4">
        <div>
          <p className="text-sm text-slate-400">
            <Link to="/markets" className="hover:underline">
              Markets
            </Link>{' '}
            › {instrumentName(symbol) ?? symbol}
          </p>
          <h1 className="text-2xl font-bold">{symbol}</h1>
        </div>
        <div className="flex items-center gap-3">
          <span className="font-mono text-3xl tabular-nums" data-testid="detail-price">
            {formatPriceToTick(ticker?.lastPrice ?? lastClose(bars), tickSize)}
          </span>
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

      <div className="flex flex-wrap items-center justify-between gap-3">
        <TimeframeTabs value={timeframe} onChange={setTimeframe} />
        <div className="flex flex-wrap items-center gap-3 text-sm text-slate-300">
          {EMA_LINES.map((line) => (
            <label key={line.period} className="flex items-center gap-1">
              <input
                type="checkbox"
                checked={emas.includes(line.period)}
                onChange={() => toggleEma(line.period)}
              />
              <span style={{ color: line.color }}>EMA {line.period}</span>
            </label>
          ))}
          <Toggle label="Volume" checked={showVolume} onChange={setShowVolume} />
          <Toggle label="Skipped candles" checked={showSkipped} onChange={setShowSkipped} />
          <Toggle label="Latest signal levels" checked={showLevels} onChange={setShowLevels} />
        </div>
      </div>

      {liveTrade && (
        <p
          className="rounded-lg border border-sky-500/40 bg-sky-500/10 px-3 py-2 text-sm text-sky-100"
          data-testid="live-trade"
        >
          <span className="font-semibold">Live trade: {tradeHeadline(liveTrade)}.</span>{' '}
          {planLine(liveTrade) ??
            (liveTrade.status === 'WAITING_FOR_ENTRY'
              ? 'Waiting for the entry price.'
              : 'The chart shows its entry, stop and targets.')}
        </p>
      )}

      <section className="rounded-xl border border-slate-800 bg-slate-900/60 p-4">
        {error && <p className="text-sm text-rose-300">Could not load candles: {error.message}</p>}
        {loading && <p className="text-sm text-slate-400">Loading candles…</p>}
        <CandleChart
          bars={bars}
          tickSize={tickSize}
          emas={emas}
          showVolume={showVolume}
          markers={markers}
          levels={levels}
          zone={zone}
          resetKey={`${symbol}:${timeframe}`}
        />
      </section>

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
        <section className="rounded-xl border border-slate-800 bg-slate-900/60 p-4">
          <h2 className="mb-3 text-sm font-medium text-slate-400">Recent AI decisions</h2>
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

/** Labelled checkbox. */
function Toggle({
  label,
  checked,
  onChange,
}: {
  label: string
  checked: boolean
  onChange: (value: boolean) => void
}) {
  return (
    <label className="flex items-center gap-1">
      <input type="checkbox" checked={checked} onChange={(e) => onChange(e.target.checked)} />
      {label}
    </label>
  )
}
