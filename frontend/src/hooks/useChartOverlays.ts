import { useQuery } from '@tanstack/react-query'
import { useMemo } from 'react'
import { fetchTrades } from '../api/autopilotApi'
import type { Trade } from '../api/autopilotTypes'
import { fetchDecision, fetchDecisions, fetchReadyTrades } from '../api/insightsApi'
import type { DecisionSummary, LevelCall, LevelCalls, ReadyTrade } from '../api/insightsTypes'
import type { ChartTimeframe } from '../api/types'
import { chartPlan, nextTrade, type ChartPlan } from '../lib/aiPlan'
import type { ChartLevel, ChartMarker, PlanZone } from '../lib/candles'
import { keyLevelLines, readyTradeLines } from '../lib/chartLevels'
import { decisionMarkers } from '../lib/decisions'
import { formatPriceToTick } from '../lib/format'
import { currentCalls } from '../lib/levelCalls'
import { liveTradesLevels, liveTradesOn, liveTradeZone } from '../lib/liveTrade'
import { LEVEL_CALLS_POLL_MS, useLevelCalls } from './useLevelCalls'
import { useNow } from './useNow'

/** How often each part is refreshed; the same as on the instrument page. */
const DECISION_POLL_MS = 60_000
const TRADES_POLL_MS = 5_000
const READY_TRADES_POLL_MS = 30_000

/** Which layers the trader has switched on. */
export interface ChartLayers {
  plan: boolean
  keyLevels: boolean
  ready: boolean
}

/** What {@link useChartOverlays} returns: what to draw on the candles, and the same data for words. */
export interface ChartOverlays {
  markers: ChartMarker[]
  levels: ChartLevel[]
  zone: PlanZone | null
  plan: ChartPlan | null
  /** Waiting and open trades, newest first; empty while they cannot be refreshed. */
  liveTrades: Trade[]
  /** True when trades could not be refreshed, so none are drawn. */
  tradesUnavailable: boolean
  latest: DecisionSummary | undefined
  calls: LevelCall[]
  record: LevelCalls | undefined
  waiting: ReadyTrade[]
  upNext: ReadyTrade | undefined
  planUnavailable: boolean
  planLoading: boolean
}

/**
 * Everything drawn over the candles of one instrument on the side-by-side page (ADR-0126): the open
 * trade, the AI's plan, its waiting trades, key levels and its buy and sell marks. The query keys are
 * those of the instrument page, so moving between the two loads nothing twice. As there, anything
 * that could not be refreshed is hidden and reported, never drawn as if it were current.
 *
 * @param symbol instrument
 * @param timeframe the chart's candle size
 * @param layers what is switched on
 * @param price the price now; undefined before the first candle
 * @param tickSize price step, for the hover notes
 */
export function useChartOverlays(
  symbol: string,
  timeframe: ChartTimeframe,
  layers: ChartLayers,
  price: number | undefined,
  tickSize: string | undefined,
): ChartOverlays {
  const now = useNow(5000)
  /** Whether an answer failed or is older than two refreshes. */
  const old = (q: { isError: boolean; isSuccess: boolean; dataUpdatedAt: number }, poll: number) =>
    q.isError || (q.isSuccess && now - q.dataUpdatedAt > 2 * poll)

  const trades = useQuery({
    queryKey: ['autopilot', 'trades', 'live'],
    queryFn: () => fetchTrades(20),
    refetchInterval: TRADES_POLL_MS,
  })
  const tradesUnavailable = old(trades, TRADES_POLL_MS)
  const liveTrades = useMemo(
    () => (tradesUnavailable ? [] : liveTradesOn(trades.data ?? [], symbol)),
    [trades.data, tradesUnavailable, symbol],
  )

  const decisions = useQuery({
    queryKey: ['insights', 'decisions', { symbol }],
    queryFn: () => fetchDecisions({ symbol, limit: 200 }),
    refetchInterval: DECISION_POLL_MS,
  })
  const latest = decisions.isError ? undefined : decisions.data?.[0]
  // Key levels come with the price-action read of the newest decision.
  const latestDetail = useQuery({
    queryKey: ['insights', 'decision', latest?.id],
    queryFn: () => fetchDecision(latest!.id),
    enabled: latest !== undefined,
    staleTime: Infinity,
  })
  const priceAction = latestDetail.data?.priceAction

  const readyTrades = useQuery({
    queryKey: ['insights', 'ready-trades', symbol],
    queryFn: () => fetchReadyTrades(symbol),
    refetchInterval: READY_TRADES_POLL_MS,
  })
  const readyUnavailable = old(readyTrades, READY_TRADES_POLL_MS)
  const waiting = useMemo(
    () =>
      readyUnavailable || !layers.ready
        ? []
        : (readyTrades.data ?? []).filter((t) => Date.parse(t.expiresAt) > now),
    [readyTrades.data, readyUnavailable, layers.ready, now],
  )

  const levelCalls = useLevelCalls(symbol)
  const callsUnavailable = old(levelCalls, LEVEL_CALLS_POLL_MS)
  const calls = useMemo(
    () => (levelCalls.data && !callsUnavailable ? currentCalls(levelCalls.data) : []),
    [levelCalls.data, callsUnavailable],
  )

  const markers = useMemo(
    () => decisionMarkers(decisions.data ?? [], timeframe, false),
    [decisions.data, timeframe],
  )
  const levels = useMemo<ChartLevel[]>(
    () => [
      ...liveTradesLevels(liveTrades),
      ...(layers.keyLevels ? keyLevelLines(priceAction) : []),
      ...readyTradeLines(waiting, (p) => formatPriceToTick(p, tickSize)),
    ],
    [liveTrades, layers.keyLevels, priceAction, waiting, tickSize],
  )
  const zone = useMemo(
    () => (liveTrades[0] ? liveTradeZone(liveTrades[0], timeframe) : null),
    [liveTrades, timeframe],
  )
  const upNext = useMemo(
    () => (price === undefined ? undefined : nextTrade(waiting, price)),
    [waiting, price],
  )
  // An open trade already shades the chart; a second box would mix them up.
  const plan = useMemo(
    () => (layers.plan ? chartPlan(calls, zone ? undefined : upNext, price) : null),
    [layers.plan, calls, zone, upNext, price],
  )

  return {
    markers,
    levels,
    zone,
    plan,
    liveTrades,
    tradesUnavailable,
    latest,
    calls,
    record: levelCalls.data,
    waiting,
    upNext,
    planUnavailable: callsUnavailable || (layers.ready && readyUnavailable),
    planLoading: levelCalls.isPending || readyTrades.isPending,
  }
}
