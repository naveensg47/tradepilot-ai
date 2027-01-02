import { requestEvidence } from './lib/decisionResult'
import { ExecutionStrip } from './components/ExecutionStrip'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { fireEvent, render, screen, within, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import type { TokenResponse } from './api/authApi'
import type {
  AutopilotStatus,
  DisciplineSettingsResponse,
  ExchangeAccount,
  KillSummary,
  PreTradeCheck,
  Trade,
  WhyNoTrades,
} from './api/autopilotTypes'
import type { BacktestDetail, StrategyConfig } from './api/backtestTypes'
import type { DecisionDetail, DecisionSummary } from './api/insightsTypes'
import type { SliceStats, StrategySearch } from './api/researchTypes'
import type { LiveAnalysis, TargetCheck, TradingStyles } from './api/signalsTypes'
import App from './App'
import { AuthProvider } from './auth/AuthProvider'
import { REFRESH_TOKEN_KEY, Session, type TokenStorage } from './auth/session'
import { applyTickers } from './lib/priceBook'

// The chart draws on a canvas, which jsdom lacks; its maths is tested in lib/candles.test.ts.
vi.mock('./components/CandleChart', () => ({
  CandleChart: ({ onInspect }: { onInspect?: (time: number) => void }) => (
    <button data-testid="candle-chart" onClick={() => onInspect?.(1)}>
      Inspect candle
    </button>
  ),
}))

// The balance chart draws on a canvas too.
vi.mock('./components/EquityChart', () => ({
  EquityChart: () => <div data-testid="equity-chart" />,
}))

// So does a found strategy's running total.
vi.mock('./components/RCurveChart', () => ({
  RCurveChart: () => <div data-testid="r-curve-chart" />,
}))

// The live price stream needs EventSource; pages get a fixed snapshot instead.
vi.mock('./hooks/useLivePrices', () => ({
  useLivePrices: () => ({
    book: applyTickers({}, [
      {
        symbol: 'BTCUSD',
        lastPrice: '67000.5',
        markPrice: '46460.57075073',
        bestBid: '67000',
        bestAsk: '67001',
        volume24h: '1520',
        timestamp: '2026-12-07T11:59:58Z',
        stale: false,
      },
    ]),
    status: {
      state: 'CONNECTED',
      since: '2026-12-07T10:00:00Z',
      lastTickAt: null,
      symbols: ['BTCUSD'],
    },
    connection: 'open',
    loadError: null,
  }),
}))

const TOKENS: TokenResponse = {
  tokenType: 'Bearer',
  accessToken: 'access',
  accessTokenExpiresAt: '2099-01-01T00:00:00Z',
  refreshToken: 'refresh-2',
  refreshTokenExpiresAt: '2099-01-14T00:00:00Z',
}

const SIGNAL: DecisionSummary = {
  aiLatencyMillis: 9100,
  id: 7,
  symbol: 'BTCUSD',
  timeframe: '1h',
  candleOpenTime: '2026-12-07T10:00:00Z',
  decidedAt: '2026-12-07T11:00:05Z',
  outcome: 'SIGNAL',
  regime: 'TRENDING_UP',
  skipReason: null,
  headline: 'Pullback to EMA 20 in an uptrend',
  direction: 'LONG',
  conviction: 4,
  entry: '67000.5',
  stop: '66500.5',
  target1: '67500',
  target2: '68000',
  target3: '68500',
  rewardToRisk: '2.4',
  signalStatus: 'STOPPED',
  resultR: '-1.00',
  aiSummary: 'Buying: the price dipped in a steady uptrend and buyers are back.',
  resultUsd: '-50.00',
  checklistScore: 78,
  checklistLine: 'Score 78 · trend ✓ R:R ✓ AI ✓ volume ✓ RSI ✓ funding ✓ OI ✗ event ✓ news n/a',
  paperExit: '66500.5',
  trade: {
    id: 1,
    status: 'CLOSED',
    contracts: 25,
    filledContracts: 25,
    entryPrice: '67010',
    exitPrice: '67320.5',
    fees: '0.50',
    pnl: '7.20',
    exitReason: 'TRAILING_STOP',
    note: null,
    closedAt: '2026-12-07T12:30:00Z',
    venue: 'TESTNET',
  },
}

const SKIPPED: DecisionSummary = {
  ...SIGNAL,
  aiLatencyMillis: null,
  id: 6,
  outcome: 'SKIPPED',
  regime: 'CHAOTIC',
  skipReason: 'REGIME_CHAOTIC',
  headline: 'ATR in its 97th percentile',
  direction: null,
  conviction: null,
  signalStatus: null,
  resultR: null,
  checklistScore: null,
  checklistLine: null,
  paperExit: null,
  trade: null,
}

const DETAIL: DecisionDetail = {
  summary: SIGNAL,
  regimeReason: 'ADX 31 with EMA 50 rising',
  skipDetail: null,
  closePrice: '67010.123',
  indicators: null,
  context: null,
  judgement: {
    trade: true,
    direction: 'LONG',
    setupType: 'TREND_PULLBACK',
    conviction: 4,
    invalidation: 'A close below the swing low',
    reasoning: 'Price pulled back to EMA 20 and held.',
    keyFactors: ['Open interest rising with price'],
    summary: 'Buying: the price dipped in a steady uptrend and buyers are back.',
  },
  ai: { model: 'claude-opus-5-5', inputTokens: 1800, outputTokens: 300, latencyMillis: 9100 },
  promptVersion: 'setup-judge-v1',
  plan: {
    direction: 'LONG',
    setupType: 'TREND_PULLBACK',
    entry: '67000.5',
    stop: '66500.5',
    target1: '67500',
    target2: '68000',
    target3: '68500',
    riskPerUnit: '500',
    rewardToRisk: '2.4',
    opposingLevel: '68200',
    contracts: 10,
    riskAmount: '50',
    notional: '670',
    leverage: '0.07',
    referenceEquity: '10000',
    status: 'STOPPED',
    bestTarget: 1,
    activatedAt: '2026-12-07T11:02:00Z',
    closedAt: '2026-12-07T13:40:00Z',
    exitPrice: '66500.5',
    resultR: '-1.00',
    maxFavourableR: '1.20',
    maxAdverseR: '-1.05',
    adoptedStrategy: null,
  },
  tracker: [
    { type: 'ACTIVATED', price: '67000.5', at: '2026-12-07T11:02:00Z', source: 'LIVE' },
    { type: 'TARGET1', price: '67500', at: '2026-12-07T12:10:00Z', source: 'LIVE' },
    { type: 'STOPPED', price: '66500.5', at: '2026-12-07T13:40:00Z', source: 'CANDLE_REPLAY' },
  ],
  checklist: {
    score: 78,
    line: 'Score 78',
    items: [
      { item: 'TREND', label: 'trend', weight: 20, status: 'PASS', detail: 'Goes with the market' },
      {
        item: 'OPEN_INTEREST',
        label: 'OI',
        weight: 10,
        status: 'FAIL',
        detail: 'No new money behind the move',
      },
      { item: 'NEWS', label: 'news', weight: 10, status: 'NA', detail: 'News arrives in Phase 3' },
    ],
  },
}

const STATUS: AutopilotStatus = {
  mode: 'PAPER',
  state: 'LOCKED_FOR_DAY',
  reasons: ["Today's loss reached your limit of $300.00. Trading restarts at midnight."],
  until: '2026-12-08T18:30:00Z',
  meters: {
    equityAtReset: 10000,
    pnlToday: -310,
    lossLimit: 300,
    tradesToday: 3,
    maxTrades: 4,
    openPositions: 0,
    maxOpenPositions: 2,
    lossStreak: 2,
    lossStreakLimit: 2,
    cooldownUntil: null,
    nextEvent: null,
  },
  latency: { state: 'HEALTHY', reason: null, p95Ms: 180, lastTickAgeMs: {}, resumesAt: null },
  killedAt: null,
  resumeAt: null,
  nextReset: '2026-12-08T18:30:00Z',
  recentEvents: [
    {
      type: 'STATE_CHANGED',
      reason: 'LOCKED_FOR_DAY',
      detail: 'Daily loss limit reached',
      at: '2026-12-08T09:00:00Z',
    },
  ],
}

const CHECKS: PreTradeCheck[] = [
  {
    decisionId: 7,
    symbol: 'BTCUSD',
    direction: 'LONG',
    checklistScore: 55,
    taken: false,
    state: 'ACTIVE',
    vetoes: [{ code: 'LOW_SCORE', message: 'Score 55 is below your minimum of 60.' }],
    riskPct: '0.5',
    checkedAt: '2026-12-08T09:00:00Z',
    mode: 'PAPER',
  },
]

const TRADES: Trade[] = [
  {
    id: 1,
    decisionId: 7,
    symbol: 'BTCUSD',
    direction: 'LONG',
    status: 'CLOSED',
    tradeType: 'SCALP',
    contracts: 25,
    filledContracts: 25,
    plannedEntry: '96000',
    stopPrice: '95000',
    takeProfitPrice: '99000',
    entryPrice: '96000',
    exitPrice: '94990',
    fees: '0.50',
    pnl: '-25.75',
    riskPct: '0.5',
    riskAmount: '25',
    exitReason: 'STOP_LOSS',
    note: null,
    createdAt: '2026-12-08T09:00:00Z',
    entryExpiresAt: '2026-12-08T11:00:00Z',
    openedAt: '2026-12-08T09:05:00Z',
    closedAt: '2026-12-08T10:00:00Z',
    plan: null,
  },
  {
    id: 2,
    decisionId: 8,
    symbol: 'BTCUSD',
    direction: 'LONG',
    status: 'OPEN',
    tradeType: 'SWING',
    tradeTypeChart: '1h',
    contracts: 4,
    filledContracts: 4,
    plannedEntry: '96000',
    stopPrice: '95000',
    takeProfitPrice: '99000',
    entryPrice: '96000',
    exitPrice: null,
    fees: null,
    pnl: null,
    riskPct: '0.5',
    riskAmount: '4',
    exitReason: null,
    note: null,
    createdAt: '2026-12-08T11:00:00Z',
    entryExpiresAt: '2026-12-08T11:30:00Z',
    openedAt: '2026-12-08T11:05:00Z',
    closedAt: null,
    plan: {
      exitPlan: 'STANDARD',
      stage: 'BREAK_EVEN',
      stopNow: '96096',
      target1: '97000',
      openContracts: 2,
      partialContracts: 2,
      target1HitAt: '2026-12-08T11:40:00Z',
      timeStopAt: '2026-12-08T17:05:00Z',
      exitReason: null,
    },
  },
]

const EXCHANGE: ExchangeAccount = {
  fetchedAt: '2026-12-08T09:30:00Z',
  testnet: true,
  asset: 'USD',
  balance: '4974.25',
  positions: [{ symbol: 'XAUTUSD', side: 'SHORT', contracts: 3, entryPrice: '2650.5' }],
  orders: [
    {
      id: 88,
      symbol: 'XAUTUSD',
      side: 'BUY',
      kind: 'STOP_LOSS',
      contracts: 3,
      price: null,
      state: 'PENDING',
      fromApp: false,
    },
  ],
  error: null,
}

const KILLED: KillSummary = {
  killedAt: '2026-12-08T09:30:00Z',
  closedPositions: ['BTCUSD long 3 contracts'],
  cancelledOrders: ['BTCUSD order 9001'],
  failures: [],
  resumeInfo: 'Trading stays off. Ask to resume and it restarts at midnight.',
}

const SETTINGS: DisciplineSettingsResponse = {
  settings: [
    {
      key: 'maxTradesPerDay',
      label: 'Trades per day',
      value: '4',
      min: '1',
      max: '20',
      stricter: 'LOWER',
      pendingValue: null,
      pendingAppliesAt: null,
    },
  ],
  tightened: [],
  nextReset: '2026-12-08T18:30:00Z',
}

const STYLES: TradingStyles = {
  styles: [
    { name: 'SCALP', timeframe: '5m', minRewardToRisk: 1.2, minConviction: 3 },
    { name: 'INTRADAY', timeframe: '15m', minRewardToRisk: 1.5, minConviction: 3 },
    { name: 'SWING', timeframe: '1h', minRewardToRisk: 1.5, minConviction: 3 },
  ],
  instruments: [
    {
      symbol: 'BTCUSD',
      style: 'SCALP',
      timeframe: '5m',
      targetPoints: 200,
      scalpTargetPoints: 200,
      chosen: false,
      changedAt: null,
    },
    {
      symbol: 'XAUTUSD',
      style: 'SCALP',
      timeframe: '5m',
      targetPoints: 10,
      scalpTargetPoints: 10,
      chosen: false,
      changedAt: null,
    },
  ],
  aiDollarsPerDay: 5,
  aiSpentToday: 0.4,
  aiCostPerCall: 0.04,
}

/** "Analyse now" for Bitcoin: a pullback buy the autopilot would take. */
const WHY_NO_TRADES: WhyNoTrades = {
  since: '2026-12-04T10:00:00Z',
  hours: 72,
  outcomes: [
    { symbol: 'BTCUSD', result: 'NO_CODE_SETUP', count: 700, avgAiLatencyMs: null },
    { symbol: 'BTCUSD', result: 'SIGNAL', count: 3, avgAiLatencyMs: 9000 },
    { symbol: 'XAUTUSD', result: 'MARKET_CLOSED', count: 300, avgAiLatencyMs: null },
  ],
  checks: { ALLOWED: 3 },
  tradingMode: 'PAPER',
  exchangeBlocker: null,
  styles: { BTCUSD: 'SCALP', XAUTUSD: 'SCALP' },
  aiSpentToday: 0.4,
  aiDollarsPerDay: 5,
}

const ANALYSIS: LiveAnalysis = {
  symbol: 'BTCUSD',
  style: 'SCALP',
  timeframe: '5m',
  candleOpenTime: '2026-12-07T09:55:00Z',
  analysedAt: '2026-12-07T10:00:04Z',
  regime: 'TRENDING_UP',
  regimeReason: 'ADX 31 and EMA 50 rising',
  verdict: 'TRADE',
  reason: 'Buying: the price dipped in a steady uptrend and buyers are stepping back in.',
  setupType: 'TREND_PULLBACK',
  setupReason: 'Pullback buy: price dipped to the 20-candle average',
  direction: 'LONG',
  levels: {
    entry: 96000,
    stop: 95850,
    target1: 96200,
    target2: 96300,
    target3: 96400,
    riskPerUnit: 150,
    rewardToRisk: 1.33,
    opposingLevel: null,
  },
  ai: {
    trade: true,
    direction: 'LONG',
    setupType: 'TREND_PULLBACK',
    conviction: 4,
    invalidation: 'Back below 95,850',
    reasoning: 'Clean pullback to the 20 EMA in an uptrend.',
    keyFactors: ['Uptrend', 'Pullback held'],
    summary: 'Buying: the price dipped in a steady uptrend and buyers are stepping back in.',
  },
  aiUnavailable: null,
}

const TARGET_CHECK: TargetCheck = {
  symbol: 'BTCUSD',
  points: 200,
  from: '2026-09-10T00:00:00Z',
  to: '2026-12-09T00:00:00Z',
  trendSetups: [
    {
      timeframe: '15m',
      setups: 796,
      reachedTarget: 560,
      stoppedFirst: 236,
      timedOut: 0,
      notFilled: 0,
      hitRatePct: 70.4,
      averageResultPoints: 70.33,
      medianStopPoints: 239.9,
      medianMinutesToTarget: 60,
      t1HitRatePct: 66.6,
      medianT1Points: 239.9,
    },
    {
      timeframe: '1h',
      setups: 339,
      reachedTarget: 265,
      stoppedFirst: 74,
      timedOut: 0,
      notFilled: 0,
      hitRatePct: 78.2,
      averageResultPoints: 3.88,
      medianStopPoints: 707.8,
      medianMinutesToTarget: 150,
      t1HitRatePct: 58.4,
      medianT1Points: 707.8,
    },
  ],
  signals: {
    timeframe: null,
    setups: 0,
    reachedTarget: 0,
    stoppedFirst: 0,
    timedOut: 0,
    notFilled: 0,
    hitRatePct: null,
    averageResultPoints: null,
    medianStopPoints: null,
    medianMinutesToTarget: null,
    t1HitRatePct: null,
    medianT1Points: null,
  },
}

/** The rules a backtest uses now. */
const LIVE_STRATEGY: StrategyConfig = {
  promptVersion: 'setup-judge-v2',
  style: 'SCALP',
  targetPoints: 200,
  minConviction: 3,
  minRewardToRisk: 1.5,
  maxRewardToRisk: 3,
  stopBufferAtr: 0.25,
  minStopAtr: 1,
  maxStopAtr: 3,
  openRoomAtr: 0.5,
  partialFraction: 0.5,
  breakEvenBufferPct: 0.1,
  trailAtrMultiple: 2,
  minStopGapAtr: 0.25,
  timeStopBars: 24,
  riskPct: 0.5,
  maxLeverage: 5,
  dailyLossPct: 3,
  maxTradesPerDay: 4,
  lossStreak: 2,
  cooldownMinutes: 60,
  blackoutBeforeMinutes: 30,
  blackoutAfterMinutes: 30,
}

/** A finished backtest: two trades, fees eating most of the profit. */
const BACKTEST: BacktestDetail = {
  summary: {
    id: 9,
    symbol: 'BTCUSD',
    timeframe: '15m',
    source: 'CODE_RULES',
    from: '2026-09-10T19:45:00Z',
    to: '2026-12-09T19:45:00Z',
    startingEquity: 10000,
    strategyVersionId: 1,
    overrides: { trailAtrMultiple: 3 },
    metrics: {
      trades: 2,
      wins: 1,
      losses: 1,
      winRatePct: 50,
      startingEquity: 10000,
      endingEquity: 10010,
      netPnl: 10,
      fees: 40,
      returnPct: 0.1,
      maxDrawdownPct: 0.5,
      profitFactor: 1.2,
      averageR: 0.1,
      bestTrade: 60,
      worstTrade: -50,
      longestLosingStreak: 1,
      exitReasons: { STOP_LOSS: 1, TRAILING_STOP: 1 },
    },
    durationMs: 310,
    createdAt: '2026-12-09T19:45:00Z',
  },
  result: {
    metrics: {} as BacktestDetail['result']['metrics'],
    trades: [
      {
        direction: 'LONG',
        signalAt: '2026-11-01T10:00:00Z',
        openedAt: '2026-11-01T10:00:00Z',
        entry: 90000,
        contracts: 400,
        stop: 89880,
        target1: 90120,
        takeProfit: 90360,
        riskPct: 0.5,
        riskAmount: 48,
        target1At: null,
        closedAt: '2026-11-01T11:00:00Z',
        exitPrice: 89879.5,
        exitReason: 'STOP_LOSS',
        fees: 20,
        pnl: -50,
        rMultiple: -1.04,
      },
      {
        direction: 'LONG',
        signalAt: '2026-11-02T10:00:00Z',
        openedAt: '2026-11-02T10:00:00Z',
        entry: 91000,
        contracts: 400,
        stop: 90880,
        target1: 91120,
        takeProfit: 91360,
        riskPct: 0.5,
        riskAmount: 48,
        target1At: '2026-11-02T10:30:00Z',
        closedAt: '2026-11-02T13:00:00Z',
        exitPrice: 91200,
        exitReason: 'TRAILING_STOP',
        fees: 20,
        pnl: 60,
        rMultiple: 1.25,
      },
    ],
    equityCurve: [
      { at: '2026-09-10T19:45:00Z', equity: 10000 },
      { at: '2026-11-01T11:00:00Z', equity: 9950 },
      { at: '2026-11-02T13:00:00Z', equity: 10010 },
    ],
    ideas: 12,
    skipped: { LOW_REWARD_TO_RISK: 7, COOLDOWN: 1 },
    notFilled: 2,
  },
  strategy: {
    id: 1,
    fingerprint: 'cb34240f950cfaca',
    config: { ...LIVE_STRATEGY, trailAtrMultiple: 3 },
    createdAt: '2026-12-09T19:45:00Z',
  },
}
BACKTEST.result.metrics = BACKTEST.summary.metrics

/** Results of one stretch of a found strategy. */
const SLICE: SliceStats = {
  trades: 48,
  wins: 26,
  winRatePct: 54.2,
  totalR: 11.3,
  avgR: 0.235,
  profitFactor: 1.5,
  maxDrawdownR: 4.1,
  longestLosingStreak: 4,
  returnPct: 5.8,
  maxDrawdownPct: 2.1,
}

/** A finished strategy search with one strategy that held up and one that did not. */
const SEARCH: StrategySearch = {
  id: 3,
  status: 'DONE',
  request: { symbols: ['BTCUSD'], years: 2, styles: ['SCALP'] },
  progress: null,
  error: null,
  startedAt: '2026-12-10T04:00:00Z',
  finishedAt: '2026-12-10T04:03:00Z',
  names: { aaaa000000000001: 'Copper Falcon', aaaa000000000002: 'Misty Wren' },
  result: {
    coverage: [],
    windows: [
      {
        symbol: 'BTCUSD',
        from: '2025-01-10T00:00:00Z',
        split: '2026-05-20T00:00:00Z',
        to: '2026-12-10T00:00:00Z',
      },
    ],
    tested: 576,
    durationMs: 4200,
    candidates: [
      {
        id: 'aaaa000000000001',
        symbol: 'BTCUSD',
        style: 'SCALP',
        family: 'TREND_PULLBACK',
        params: { fast: 9, slow: 21 },
        timeframe: '15m',
        stopPoints: 200,
        targetPoints: 300,
        breakEvenAtR: 1,
        timeStopBars: 12,
        training: SLICE,
        unseen: SLICE,
        recent: SLICE,
        profitableQuarters: 5,
        quarters: 7,
        verdict: 'HELD_UP',
        curve: [],
      },
      {
        id: 'aaaa000000000002',
        symbol: 'BTCUSD',
        style: 'SCALP',
        family: 'EMA_CROSS',
        params: { fast: 9, slow: 21 },
        timeframe: '5m',
        stopPoints: 150,
        targetPoints: 200,
        breakEvenAtR: 0,
        timeStopBars: 12,
        training: SLICE,
        unseen: { ...SLICE, totalR: -6, avgR: -0.12 },
        recent: SLICE,
        profitableQuarters: 2,
        quarters: 7,
        verdict: 'FAILED',
        curve: [],
      },
    ],
  },
}

/** Adoptions made during a test. */
let adoptedNow: unknown[] = []

/** Answers the app's API calls from fixtures, by URL. */
function api(url: string, init?: RequestInit): Response {
  const ok = (body: unknown) => new Response(JSON.stringify(body), { status: 200 })
  if (url === '/api/v1/auth/login') {
    const { password } = JSON.parse(String(init?.body)) as { password: string }
    return password === 'correct horse battery' ? ok(TOKENS) : new Response('{}', { status: 401 })
  }
  if (url === '/api/v1/auth/me')
    return ok({ id: 'u1', email: 'naveen@example.com', roles: ['USER'] })
  if (url === '/api/v1/autopilot/status') return ok(STATUS)
  if (url.startsWith('/api/v1/autopilot/why-no-trades')) return ok(WHY_NO_TRADES)
  if (url.startsWith('/api/v1/autopilot/checks')) return ok(CHECKS)
  if (url === '/api/v1/autopilot/mode') {
    const mode = init?.method === 'PUT' ? 'EXCHANGE' : 'PAPER'
    return ok({
      mode,
      exchangeAvailable: true,
      blocker: null,
      testnet: true,
      exchange: 'delta-india',
    })
  }
  if (url === '/api/v1/autopilot/trades/2/close' && init?.method === 'POST')
    return ok({ message: 'A market order to close the trade was sent to Delta.' })
  if (url === '/api/v1/autopilot/trades/1')
    return ok({
      trade: TRADES[0],
      events: [{ at: TRADES[0].closedAt, type: 'CLOSED', detail: 'Journal close' }],
    })
  if (url.startsWith('/api/v1/autopilot/trades')) return ok(TRADES)
  if (url === '/api/v1/autopilot/venue')
    return ok({
      venue: 'TESTNET',
      testnet: true,
      testnetKey: true,
      liveKey: false,
      liveAllowed: true,
      openTrades: 0,
      blocker: null,
      balance: null,
    })
  if (url === '/api/v1/autopilot/exchange') return ok(EXCHANGE)
  if (url === '/api/v1/autopilot/kill') return ok(KILLED)
  if (url === '/api/v1/discipline') return ok(SETTINGS)
  // the limit is far above what a trade reaches; a strategy trade risks 1.5%
  if (url === '/api/v1/discipline/mood')
    return ok({
      current: null,
      waiting: false,
      risk: { limit: '30', bestSetup: '3', otherSetups: '1.5' },
      moods: [],
      nextReset: '2026-12-11T18:30:00Z',
    })
  if (url.startsWith('/api/v1/backtests/live-strategy')) return ok(LIVE_STRATEGY)
  if (url === '/api/v1/backtests' && init?.method === 'POST') {
    const body = JSON.parse(String(init.body)) as { overrides?: { trailAtrMultiple?: number } }
    return body.overrides?.trailAtrMultiple === 3
      ? new Response(JSON.stringify(BACKTEST), { status: 201 })
      : new Response(JSON.stringify({ detail: 'Only 10 15m candles are stored for BTCUSD.' }), {
          status: 422,
        })
  }
  if (url.startsWith('/api/v1/backtests')) return ok([])
  if (url.startsWith('/api/v1/strategy-searches/3')) return ok(SEARCH)
  if (url.startsWith('/api/v1/strategy-searches')) return ok([{ ...SEARCH, result: null }])
  if (url === '/api/v1/adopted-strategies' && init?.method === 'POST') {
    adoptedNow = [
      {
        id: 1,
        name: 'Copper Falcon',
        symbol: 'BTCUSD',
        style: 'SCALP',
        family: 'TREND_PULLBACK',
        timeframe: '15m',
        params: { fast: 9, slow: 21 },
        stopPoints: 200,
        targetPoints: 300,
        breakEvenAtR: 1,
        timeStopBars: 12,
        candidateId: 'aaaa000000000001',
        adoptedAt: '2026-12-10T04:05:00Z',
      },
    ]
    return new Response(JSON.stringify(adoptedNow[0]), { status: 201 })
  }
  if (url === '/api/v1/adopted-strategies') return ok(adoptedNow)
  if (url.startsWith('/api/v1/strategy-records')) return ok([])
  if (url === '/api/v1/adopted-strategies/live')
    return ok([
      {
        adoptedStrategyId: 1,
        symbol: 'BTCUSD',
        style: 'SCALP',
        checkedAt: '2026-12-10T05:00:00Z',
        note: 'No signal on the last 15m candle.',
        open: 0,
        closed: 4,
        wins: 3,
        pnl: 6.4,
      },
    ])
  if (url === '/api/v1/signals/styles') return ok(STYLES)
  if (url === '/api/v1/signals/policy') {
    return ok({
      aiReads: {
        enabled: true,
        symbols: ['XAUTUSD'],
        everyMinutes: 15,
        fastEveryMinutes: 10,
        fastWindows: ['London open'],
        everyMinutesBySymbol: {},
      },
      setupQuality: {
        enabled: true,
        minConviction: 4,
        minScore: 75,
        needBigPicture: true,
        standardSharePct: 40,
      },
    })
  }
  if (url === '/api/v1/signals/styles/XAUTUSD') {
    const { style } = JSON.parse(String(init?.body)) as { style: 'SWING' }
    return ok({
      ...STYLES,
      instruments: [
        STYLES.instruments[0],
        {
          symbol: 'XAUTUSD',
          style,
          timeframe: '1h',
          targetPoints: null,
          scalpTargetPoints: 10,
          chosen: true,
          changedAt: '2026-12-09T15:00:00Z',
        },
      ],
    })
  }
  if (url === '/api/v1/signals/analyse/BTCUSD') return ok(ANALYSIS)
  if (url.startsWith('/api/v1/signals/target-check')) return ok(TARGET_CHECK)
  if (url.startsWith('/api/v1/calendar/events')) return ok([])
  if (url === '/api/v1/insights/closures')
    return ok([
      {
        symbol: 'XAUTUSD',
        reason: 'Weekend pause',
        holiday: null,
        reopensAt: '2026-12-13T23:00:00Z',
      },
    ])
  if (url === '/api/v1/insights/decisions/6')
    return ok({
      ...DETAIL,
      summary: SKIPPED,
      regimeReason: SKIPPED.headline,
      ai: null,
      promptVersion: null,
      judgement: null,
      plan: null,
      tracker: [],
      checklist: null,
    } satisfies DecisionDetail)
  if (url.startsWith('/api/v1/insights/decisions/7')) return ok(DETAIL)
  if (url.startsWith('/api/v1/insights/decisions')) return ok([SIGNAL, SKIPPED])
  if (url.startsWith('/api/v1/market/instruments'))
    return ok([
      {
        symbol: 'BTCUSD',
        contractType: 'perpetual_futures',
        tickSize: '0.5',
        contractValue: '0.001',
        tradable: true,
      },
    ])
  if (url.startsWith('/api/v1/market/candles')) return ok([])
  if (url.startsWith('/api/v1/market/context'))
    return ok({
      symbol: 'BTCUSD',
      available: true,
      fundingRatePct: '0.01',
      openInterestContracts: '120000',
      openInterestUsd: '8040000',
      openInterestChangeUsd6h: '-250000',
      timestamp: '2026-12-07T11:59:00Z',
    })
  return new Response('{}', { status: 404 })
}

/** In-memory token storage, optionally already holding a refresh token. */
function storage(signedIn: boolean): TokenStorage {
  const data = new Map<string, string>(signedIn ? [[REFRESH_TOKEN_KEY, 'refresh-1']] : [])
  return {
    getItem: (k) => data.get(k) ?? null,
    setItem: (k, v) => void data.set(k, v),
    removeItem: (k) => void data.delete(k),
  }
}

/** Renders the app at a URL with a fresh query cache. */
function renderAt(path: string, signedIn: boolean) {
  const session = new Session(storage(signedIn), async () => TOKENS)
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  return render(
    <QueryClientProvider client={client}>
      <MemoryRouter initialEntries={[path]}>
        <AuthProvider session={session}>
          <App />
        </AuthProvider>
      </MemoryRouter>
    </QueryClientProvider>,
  )
}

describe('App', () => {
  beforeEach(() => {
    vi.stubGlobal(
      'fetch',
      vi.fn(async (input: RequestInfo | URL, init?: RequestInit) => api(String(input), init)),
    )
  })

  afterEach(() => {
    vi.unstubAllGlobals()
  })

  it('has seven menu entries on Delta, and keeps the entry of an area lit on every page inside it', async () => {
    renderAt('/review/journal', true)
    const menu = await screen.findByRole('navigation', { name: 'Main' })
    const names = within(menu)
      .getAllByRole('link')
      .map((link) => link.textContent)
    expect(names).toEqual([
      'Home',
      'Trades',
      'Charts',
      'Autopilot',
      'Strategies',
      'Results',
      'Settings',
    ])
    expect(within(menu).getByRole('link', { current: 'page' })).toHaveTextContent('Trades')
    const parts = await screen.findByRole('navigation', { name: 'Trades' })
    expect(within(parts).getByRole('link', { name: 'Journal' })).toHaveAttribute(
      'aria-current',
      'page',
    )
  })
  it('opens the rest of the menu from More in the bottom bar, and Escape closes it', async () => {
    renderAt('/', true)
    const bar = await screen.findByRole('navigation', { name: 'Quick menu' })
    expect(within(bar).getAllByRole('link')).toHaveLength(4)
    const more = within(bar).getByRole('button', { name: 'More' })
    fireEvent.click(more)
    expect(more).toHaveAttribute('aria-expanded', 'true')
    const strategies = within(screen.getByRole('navigation', { name: 'Main' })).getByRole('link', {
      name: 'Strategies',
    })
    expect(strategies).toHaveFocus()
    fireEvent.keyDown(strategies, { key: 'Escape' })
    expect(more).toHaveAttribute('aria-expanded', 'false')
    expect(more).toHaveFocus()
  })
  it('opens the practice record from the old Review desk address', async () => {
    renderAt('/review', true)
    expect(await screen.findByLabelText('Review instrument', {}, { timeout: 3000 })).toBeVisible()
  })
  it('opens Autopilot from the old risk center address', async () => {
    renderAt('/review/risk', true)
    expect(await screen.findByRole('heading', { name: 'Autopilot' })).toBeVisible()
  })
  it('opens the missed cohort without inferring an outcome', async () => {
    renderAt('/review/missed', true)
    expect(await screen.findByLabelText('Opportunity state')).toHaveValue('Missed')
  })
  it('shows recorded journal events and preserves missing version disclosure', async () => {
    renderAt('/review/journal', true)
    expect(await screen.findByText(/Journal close/)).toBeVisible()
    expect(screen.getByText(/Historical settings version/)).toBeVisible()
  })
  it('separates the historical challenger from an abstaining selector', async () => {
    renderAt('/review/lab', true)
    expect(await screen.findByText(/No eligible strategy/)).toBeVisible()
    expect(screen.getByLabelText('Instrument')).toHaveValue('XAUTUSD')
    fireEvent.change(screen.getByLabelText('Instrument'), { target: { value: 'BTCUSD' } })
    expect(screen.getByLabelText('Lab instrument')).toHaveValue('BTCUSD')
    fireEvent.change(screen.getByLabelText('Evaluation month'), { target: { value: '2026-07' } })
    expect(screen.getByText(/2026-05 and 2026-06/)).toBeVisible()
  })
  it('sends a signed-out user to sign in, then to the account choice and back to their page', async () => {
    renderAt('/insights', false)
    const user = userEvent.setup()
    await user.type(await screen.findByLabelText('Email'), 'naveen@example.com')
    await user.type(screen.getByLabelText('Password'), 'correct horse battery')
    await user.click(screen.getByRole('button', { name: 'Sign in' }))

    expect(await screen.findByRole('heading', { name: 'Which account?' })).toBeInTheDocument()
    await user.click(screen.getByRole('link', { name: 'Go back to the page you were on' }))
    expect(await screen.findByRole('heading', { name: 'AI Insights' })).toBeInTheDocument()
    expect(await screen.findByText('Buy')).toBeInTheDocument()
    expect(await screen.findByRole('status', { name: 'Market closed' })).toHaveTextContent(
      /closed for the weekend\. The AI does not look for trades until/,
    )
    expect(
      screen.getByText(
        'Buy Bitcoin at 67,000.5. Stop-loss 66,500.5. Take profit 67,500.0 to 68,500.0.',
      ),
    ).toBeInTheDocument()
    // your own trade's closing price, not the paper one
    expect(
      screen.getByText(/^Your trade: in at 67,010\.0, closed at 67,320\.5/),
    ).toBeInTheDocument()
    expect(
      screen.getByText('The market is too jumpy right now, so it stayed out.'),
    ).toBeInTheDocument()
    await user.click(screen.getByRole('button', { name: 'Account' }))
    expect(screen.getByText('naveen@example.com')).toBeInTheDocument()
  })

  it('opens the panic page straight after sign-in, without the account choice', async () => {
    renderAt('/panic', false)
    const user = userEvent.setup()
    await user.type(await screen.findByLabelText('Email'), 'naveen@example.com')
    await user.type(screen.getByLabelText('Password'), 'correct horse battery')
    await user.click(screen.getByRole('button', { name: 'Sign in' }))
    await waitFor(() => expect(screen.queryByLabelText('Email')).not.toBeInTheDocument())
    expect(screen.queryByText('Which account?')).not.toBeInTheDocument()
  })

  it('opens a separate workspace for Zerodha and switches back to Delta', async () => {
    renderAt('/accounts', true)
    const user = userEvent.setup()
    await user.click(await screen.findByRole('link', { name: /^Zerodha/ }))

    const menu = await screen.findByRole('navigation', { name: 'Main' })
    const names = () =>
      within(screen.getByRole('navigation', { name: 'Main' }))
        .getAllByRole('link')
        .map((link) => link.textContent)
    expect(names()).toEqual([
      'Home',
      'Charts',
      'Options',
      'Trades',
      'Strategies',
      'Results',
      'Settings',
    ])
    expect(within(menu).getByRole('link', { current: 'page' })).toHaveTextContent('Home')
    expect(screen.getByText('Paper only')).toBeInTheDocument()
    // Delta's stop button and prices stay in the Delta account.
    expect(screen.queryByRole('button', { name: /stop everything/i })).not.toBeInTheDocument()
    expect(screen.queryByText(/67,000/)).not.toBeInTheDocument()

    await user.click(screen.getByRole('button', { name: /^Broker account: Zerodha/ }))
    await user.click(
      within(screen.getByRole('navigation', { name: 'Broker accounts' })).getByRole('link', {
        name: /Delta Exchange/,
      }),
    )
    expect(await screen.findByRole('button', { name: /stop everything/i })).toBeInTheDocument()
    expect(names()).toContain('Autopilot')
  })

  it('has a tab for each trade type in the Zerodha account', async () => {
    renderAt('/zerodha/trades', true)
    const user = userEvent.setup()
    const tabs = await screen.findByRole('navigation', { name: 'Trade type' })
    expect(within(tabs).getByRole('link', { current: 'page' })).toHaveTextContent('All')

    for (const tab of ['Scalp', 'Intraday', 'Swing']) {
      await user.click(
        within(screen.getByRole('navigation', { name: 'Trade type' })).getByRole('link', {
          name: tab,
        }),
      )
      expect(
        within(screen.getByRole('navigation', { name: 'Trade type' })).getByRole('link', {
          current: 'page',
        }),
      ).toHaveTextContent(tab)
      expect(
        within(screen.getByRole('navigation', { name: 'Main' })).getByRole('link', {
          current: 'page',
        }),
      ).toHaveTextContent('Trades')
    }
  })

  it('opens the old Nifty and Sensex address in the Zerodha account', async () => {
    renderAt('/indexes', true)
    expect(
      await screen.findByRole('button', { name: /^Broker account: Zerodha/ }),
    ).toBeInTheDocument()
  })

  it('says why a sign-in failed', async () => {
    renderAt('/login', false)
    const user = userEvent.setup()
    await user.type(screen.getByLabelText('Email'), 'naveen@example.com')
    await user.type(screen.getByLabelText('Password'), 'wrong password!!')
    await user.click(screen.getByRole('button', { name: 'Sign in' }))
    expect(await screen.findByRole('alert')).toHaveTextContent('Email or password is not right.')
  })

  it('traces a declined read without claiming a model call or a fill', async () => {
    renderAt('/insights/6', true)
    const trace = await screen.findByLabelText('How this read was made')
    expect(trace).toHaveTextContent(/Read #6 .*AI not asked$/)
    expect(screen.getByRole('region', { name: 'Why no trade' })).toBeInTheDocument()
    expect(screen.queryByRole('region', { name: 'Your account' })).toBeNull()
  })

  it('explains one decision with code-computed levels rounded to the tick', async () => {
    renderAt('/insights/7', true)
    expect(
      await screen.findByText(
        'Buy Bitcoin at 67,000.5. Stop-loss 66,500.5. Take profit 67,500.0 to 68,500.0.',
      ),
    ).toBeInTheDocument()
    expect(await screen.findByText('AI call · 9.10 s')).toBeInTheDocument()
    fireEvent.change(await screen.findByLabelText('Search decisions'), {
      target: { value: 'unmatched-query' },
    })
    fireEvent.click(screen.getByRole('button', { name: 'Clear search and filters' }))
    expect(screen.getByLabelText('Search decisions')).toHaveValue('')
    // in the list card and in the panel
    expect(
      screen.getAllByText('Buying: the price dipped in a steady uptrend and buyers are back.'),
    ).not.toHaveLength(0)
    expect(
      await screen.findByText('On paper: closed at 66,500.5 · Stop-loss hit · lost $50.00'),
    ).toBeInTheDocument()
    // The real trade's own closing price, in the list and in the panel, apart from the paper one.
    expect(
      screen.getByText(
        'Your trade: in at 67,010.0, closed at 67,320.5 · Trailing stop hit · won $7.20 after $0.50 fees',
      ),
    ).toBeInTheDocument()
    const account = screen.getByRole('region', { name: 'Your account' })
    expect(within(account).getByText('67,320.5')).toBeInTheDocument()
    expect(screen.getByText('AI confidence: High')).toBeInTheDocument()
    // The technical record is still there, folded under Details.
    expect(screen.getByText(/Details for learning/)).toBeInTheDocument()
    expect(screen.getByText('Why (from Claude)')).toBeInTheDocument()
    expect(screen.getByLabelText('How this read was made')).toHaveTextContent(
      /Read #7 .*AI asked.*setup-judge-v1/,
    )
    expect(screen.getByText('Price pulled back to EMA 20 and held.')).toBeInTheDocument()
    expect(
      screen.getByText('Levels and size (computed by code, not by the AI)'),
    ).toBeInTheDocument()
    // stop in the plain plan, the Details table and the stop step
    expect(await screen.findAllByText('66,500.5')).toHaveLength(3)
    expect(screen.getByText('10 contracts')).toBeInTheDocument()
    expect(
      screen.getByText('If followed exactly (practice tracker): Stopped · -1R'),
    ).toBeInTheDocument()
    expect(screen.getByText('Target 1 reached')).toBeInTheDocument()
    expect(screen.getByText('rebuilt from candles')).toBeInTheDocument()
  })

  it('opens Home with one answer, then now, next and what needs a look', async () => {
    renderAt('/', true)
    expect(await screen.findByRole('heading', { name: 'Home' })).toBeInTheDocument()
    const panel = await screen.findByRole('region', { name: 'Right now' })
    expect(await within(panel).findByText('Done for today')).toBeInTheDocument()
    expect(within(panel).getByRole('status', { name: 'State' })).toHaveTextContent(
      "Today's loss reached your limit of $300.00.",
    )
    const nowCell = within(panel).getByRole('region', { name: 'Now' })
    expect(await within(nowCell).findByRole('link', { name: 'Bitcoin' })).toBeInTheDocument()
    expect(within(panel).getByRole('region', { name: 'Next' })).toBeInTheDocument()
    expect(await within(panel).findByText('Nothing right now.')).toBeInTheDocument()
    expect(await screen.findByText('−$310.00')).toBeInTheDocument()
    // the win rate counts placed trades, the same ones as Trades with "7 days" (ADR-0164)
    expect(await screen.findByText('0 of 1 trade, after fees')).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Trades won, 7 days' })).toHaveAttribute(
      'href',
      '/positions?dates=7d',
    )
    const menu = screen.getByRole('navigation', { name: 'Main' })
    expect(within(menu).getByRole('link', { name: 'Home' })).toHaveAttribute('aria-current', 'page')
  })

  it('says the markets are closed instead of ready to trade, on Home and in the top bar', async () => {
    const closed = ['BTCUSD', 'XAUTUSD'].map((symbol) => ({
      symbol,
      reason: 'Weekend pause',
      holiday: null,
      reopensAt: new Date(Date.now() + 86_400_000).toISOString(),
    }))
    vi.stubGlobal(
      'fetch',
      vi.fn(async (input: RequestInfo | URL, init?: RequestInit) => {
        const url = String(input)
        if (url === '/api/v1/autopilot/status')
          return new Response(JSON.stringify({ ...STATUS, state: 'ACTIVE', reasons: [] }))
        if (url === '/api/v1/insights/closures') return new Response(JSON.stringify(closed))
        return api(url, init)
      }),
    )
    renderAt('/', true)
    expect(await screen.findByText('Closed for the weekend')).toBeInTheDocument()
    expect(await screen.findByRole('link', { name: /^Closed until/ })).toHaveAttribute(
      'href',
      '/autopilot',
    )
    expect(screen.queryByText('Ready to trade')).not.toBeInTheDocument()
  })

  it('shows the instrument page with price, funding and recent decisions', async () => {
    renderAt('/markets/btcusd', true)
    expect(await screen.findByRole('heading', { name: 'BTCUSD' })).toBeInTheDocument()
    expect(await screen.findByText('+0.0100%')).toBeInTheDocument()
    expect(await screen.findByText('Stop-loss hit · lost $50.00')).toBeInTheDocument()
    const expand = screen.getByRole('button', { name: 'Expand chart' })
    fireEvent.click(expand)
    expect(expand).toHaveAccessibleName('Restore split view')
    fireEvent.keyDown(expand, { key: 'Escape' })
    expect(expand).toHaveAccessibleName('Expand chart')
    fireEvent.click(screen.getByTestId('candle-chart'))
    expect(await screen.findByText(/No loaded read in candle/)).toBeInTheDocument()
    expect(screen.getByLabelText('Selected decision')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: '15m' })).toHaveAttribute('aria-pressed', 'true')
  })

  it('lists the running trade on the Markets page chart, asking only for running trades', async () => {
    renderAt('/markets', true)
    const trade = await screen.findByLabelText('Live trade')
    expect(within(trade).getByText('Buy')).toBeInTheDocument()
    expect(within(trade).getByText(/Bitcoin · 4 contracts/)).toBeInTheDocument()
    expect(within(trade).getByText(/^Entry \(buy\)/)).toBeInTheDocument()
    // the quote in this test is days old, so no profit or loss is made up from it
    expect(within(trade).getByText('No live price')).toBeInTheDocument()
    expect(vi.mocked(fetch).mock.calls.map(([url]) => String(url))).toContain(
      '/api/v1/autopilot/trades?limit=200&from=2100-01-01T00%3A00%3A00Z',
    )
  })

  it('opens the charts side by side with one candle size for all of them', async () => {
    renderAt('/markets', true)
    const user = userEvent.setup()
    await user.click(await screen.findByRole('link', { name: 'Side by side' }))
    expect(await screen.findByRole('heading', { name: 'Side by side' })).toBeInTheDocument()
    const bitcoin = await screen.findByRole('region', { name: 'Bitcoin' })
    expect(within(bitcoin).getByTestId('candle-chart')).toBeInTheDocument()
    // the quote in this test is days old, and the open trade is listed under the chart
    expect(within(bitcoin).getByText(/check the feed/)).toBeInTheDocument()
    expect(await within(bitcoin).findByLabelText('Live trade')).toBeInTheDocument()
    expect(within(bitcoin).getByRole('link', { name: /Full chart/ })).toHaveAttribute(
      'href',
      '/markets/BTCUSD',
    )
    await user.click(screen.getByRole('button', { name: '1h' }))
    expect(screen.getByRole('button', { name: '1h' })).toHaveAttribute('aria-pressed', 'true')
    expect(within(bitcoin).getByRole('region', { name: /AI's plan/ })).toBeInTheDocument()
    await user.click(screen.getByRole('checkbox', { name: 'AI plan' }))
    expect(within(bitcoin).queryByRole('region', { name: /AI's plan/ })).toBeNull()
    localStorage.removeItem('tradepilot.chart.timeframe')
  })

  it('shows why the autopilot is not trading and what each signal met', async () => {
    renderAt('/autopilot', true)
    expect(await screen.findByRole('heading', { name: 'Autopilot' })).toBeInTheDocument()
    // in the top bar and on the status card
    await waitFor(() => expect(screen.getAllByText('Done for today')).toHaveLength(2))
    expect(
      screen.getByText("Today's loss reached your limit of $300.00. Trading restarts at midnight."),
    ).toBeInTheDocument()
    expect(screen.getByText('$310.00 of $300.00')).toBeInTheDocument()
    expect(screen.getByRole('meter', { name: 'Loss today' })).toHaveAttribute(
      'aria-valuenow',
      '100',
    )
  })

  it('splits the Autopilot page into Now, Ideas and Setup, each with its own address', async () => {
    renderAt('/autopilot', true)
    const user = userEvent.setup()
    const parts = await screen.findByRole('navigation', { name: 'Autopilot' })
    expect(within(parts).getByRole('link', { name: 'Now' })).toHaveAttribute('aria-current', 'page')
    expect(await screen.findByRole('region', { name: 'Why no trades' })).toBeInTheDocument()
    expect(screen.queryByRole('radio', { name: /Real orders on Delta/ })).not.toBeInTheDocument()

    await user.click(within(parts).getByRole('link', { name: 'Ideas' }))
    expect(await screen.findByText('Score 55 is below your minimum of 60.')).toBeInTheDocument()
    expect(screen.getByText('Blocked by your limits')).toBeInTheDocument()
    expect(within(parts).getByRole('link', { name: 'Now' })).not.toHaveAttribute('aria-current')

    await user.click(within(parts).getByRole('link', { name: 'Setup' }))
    expect(await screen.findByRole('radio', { name: /Real orders on Delta/ })).toBeInTheDocument()
    expect(screen.getByRole('link', { name: /Where trades go/ })).toHaveAttribute(
      'href',
      '/autopilot/setup',
    )
  })

  it('says why the autopilot has been quiet and what to fix first', async () => {
    renderAt('/autopilot', true)
    const card = await screen.findByRole('region', { name: 'Why no trades' })
    expect(
      await within(card).findByText('Bitcoin (Scalp): 703 candles checked, 3 trade ideas'),
    ).toBeInTheDocument()
    expect(within(card).getByText('No setup on the chart (AI not asked)')).toBeInTheDocument()
    expect(within(card).getByText(/went to practice mode/)).toBeInTheDocument()
  })

  it('analyses the market now and shows the plan levels', async () => {
    renderAt('/markets/btcusd', true)
    const user = userEvent.setup()
    await user.click(await screen.findByRole('button', { name: 'Analyse now' }))
    expect(
      await screen.findByText('Buy now: the autopilot would take this trade.'),
    ).toBeInTheDocument()
    expect(screen.getByRole('button', { name: '5m' })).toHaveAttribute('aria-pressed', 'true')
  })

  it('asks once more before sending testnet orders', async () => {
    renderAt('/autopilot/setup', true)
    const user = userEvent.setup()
    await user.click(await screen.findByRole('radio', { name: /Real orders on Delta/ }))
    expect(screen.getByRole('alert')).toHaveTextContent('sent to the Delta testnet at once')
    await user.click(screen.getByRole('button', { name: 'Yes, send testnet orders' }))
    expect(await screen.findByRole('radio', { name: /Real orders on Delta/ })).toHaveAttribute(
      'aria-checked',
      'true',
    )
  })

  it('chooses a trading style per instrument', async () => {
    renderAt('/settings/signals', true)
    const user = userEvent.setup()
    const btc = await screen.findByRole('radiogroup', { name: /Bitcoin.*trading style/ })
    expect(within(btc).getByRole('radio', { name: /Scalp/, checked: true })).toHaveTextContent(
      'Aims for 200 points first',
    )
    expect(screen.getByText(/Spent today: \$0\.40/)).toBeInTheDocument()
    expect(await screen.findByText('Standard setups risk 40% of it.')).toBeInTheDocument()
    expect(
      screen.getByText('Gold: every 15 minutes, every 10 minutes in London open.'),
    ).toBeInTheDocument()
    const gold = screen.getByRole('radiogroup', { name: /Gold.*trading style/ })
    await user.click(within(gold).getByRole('radio', { name: /Swing/ }))
    expect(await within(gold).findByRole('radio', { name: /Swing/, checked: true })).toBeVisible()
  })

  it('runs the target check and says which candle size did best', async () => {
    renderAt('/settings/signals', true)
    const user = userEvent.setup()
    await user.click(await screen.findByRole('button', { name: 'Check' }))
    expect(
      await screen.findByText(/15-minute candles did best: \+70\.3 points per setup/),
    ).toBeInTheDocument()
    expect(screen.getByText('70.4% of 796')).toBeInTheDocument()
    expect(screen.getByText(/The AI made no trades in this period/)).toBeInTheDocument()
  })

  it('shows real trades with the result after fees and what Delta holds', async () => {
    renderAt('/positions', true)
    const finished = (await screen.findByText('Stop-loss hit')).closest('table')!
    expect(within(finished).getAllByText('−$25.75').length).toBeGreaterThan(0)
    expect(screen.getByText('$0.50')).toBeInTheDocument() // fees paid
    expect(await screen.findByText('$4,974.25')).toBeInTheDocument()
    expect(screen.getByText('Stop-loss')).toBeInTheDocument()
    expect(screen.getAllByText('Sell').length).toBeGreaterThan(0)
    fireEvent.change(screen.getByLabelText('Search finished trades'), {
      target: { value: 'unmatched-query' },
    })
    expect(within(finished).queryByText('Stop-loss hit')).toBeNull()
    expect(screen.getByText('Bitcoin · 4 contracts')).toBeVisible()
  })

  it('splits the trades into scalp, intraday and swing (ADR-0114)', async () => {
    renderAt('/positions', true)
    const user = userEvent.setup()
    const tabs = await screen.findByRole('tablist', { name: 'Trade type' })
    expect(within(tabs).getByRole('tab', { name: 'All 2' })).toHaveAttribute(
      'aria-selected',
      'true',
    )
    expect(within(tabs).getByRole('tab', { name: 'Scalp 1' })).toBeInTheDocument()
    expect(within(tabs).getByRole('tab', { name: 'Intraday 0' })).toBeInTheDocument()
    const byType = screen.getByRole('region', { name: 'Results by trade type' })
    expect(within(byType).getByText('−$25.75')).toBeInTheDocument()

    await user.click(within(tabs).getByRole('tab', { name: 'Swing 1' }))

    expect(screen.queryByLabelText('Search finished trades')).toBeNull()
    expect(screen.getByText('Bitcoin · 4 contracts')).toBeInTheDocument()
    expect(screen.queryByRole('region', { name: 'Results by trade type' })).toBeNull()

    await user.click(within(tabs).getByRole('tab', { name: 'Intraday 0' }))
    expect(screen.getByText(/No intraday trades in the last 50 yet/)).toBeInTheDocument()
    expect(screen.getByText('Bitcoin · 4 contracts')).toBeVisible()
    expect(screen.queryByText(/No exchange trades recorded/)).toBeNull()
  })

  it('shows the trade manager plan and closes a trade after one confirming click', async () => {
    renderAt('/positions', true)
    const user = userEvent.setup()
    expect(await screen.findByText('Bitcoin · 4 contracts')).toBeInTheDocument()
    expect(screen.getByText('Stop at break-even')).toBeInTheDocument()
    expect(screen.getByText(/2 contracts taken off at target 1/)).toBeInTheDocument()
    expect(screen.getByText('SL now').nextElementSibling).toHaveTextContent('96,096')
    expect(screen.getByRole('link', { name: 'Review decision' })).toHaveAttribute(
      'href',
      expect.stringMatching(/^\/insights\/\d+$/),
    )
    await user.click(screen.getByRole('button', { name: 'Close trade' }))
    expect(
      screen.getByText('Close the rest of this trade at the market price now?'),
    ).toBeInTheDocument()
    await user.click(screen.getByRole('button', { name: 'Yes, close' }))
    expect(
      await screen.findByText('A market order to close the trade was sent to Delta.'),
    ).toBeInTheDocument()
  })

  it('starts emergency confirmation on Cancel and restores the trigger on dismissal', async () => {
    renderAt('/markets', true)
    const user = userEvent.setup()
    const trigger = await screen.findByRole('button', { name: 'Stop everything' })
    await user.click(trigger)
    const cancel = within(screen.getByRole('dialog')).getByRole('button', { name: 'Cancel' })
    expect(cancel).toHaveFocus()
    await user.click(cancel)
    expect(screen.queryByRole('dialog')).toBeNull()
    expect(trigger).toHaveFocus()
  })

  it('keeps the same pending stop when hidden and reopened', async () => {
    let finish!: (response: Response) => void
    const pending = new Promise<Response>((resolve) => {
      finish = resolve
    })
    const press = vi.fn(() => pending)
    vi.stubGlobal(
      'fetch',
      vi.fn(async (input: RequestInfo | URL, init?: RequestInit) =>
        String(input) === '/api/v1/autopilot/kill' ? press() : api(String(input), init),
      ),
    )
    renderAt('/markets', true)
    const user = userEvent.setup()
    const trigger = await screen.findByRole('button', { name: 'Stop everything' })
    await user.click(trigger)
    await user.click(screen.getByRole('button', { name: 'Yes, stop everything' }))
    await user.click(screen.getByRole('button', { name: 'Hide while stopping' }))
    await user.click(trigger)
    expect(screen.getByRole('button', { name: 'Stopping…' })).toBeDisabled()
    finish(new Response(JSON.stringify(KILLED)))
    expect(await screen.findByText('Autopilot stopped.')).toBeInTheDocument()
    expect(press).toHaveBeenCalledTimes(1)
  })

  it('asks before the kill switch and then says what it closed', async () => {
    renderAt('/markets', true)
    const user = userEvent.setup()
    await user.click(await screen.findByRole('button', { name: 'Stop everything' }))
    expect(screen.getByRole('dialog')).toHaveTextContent(
      'For the designated owner, it also attempts to close',
    )
    await user.click(screen.getByRole('button', { name: 'Yes, stop everything' }))
    expect(await screen.findByText('Autopilot stopped.')).toBeInTheDocument()
    expect(screen.getByText('Closed: BTCUSD long 3 contracts.')).toBeInTheDocument()
    expect(screen.getByText('Cancelled: BTCUSD order 9001.')).toBeInTheDocument()
  })

  it('tells the user a looser limit waits until midnight', async () => {
    renderAt('/settings/discipline', true)
    const user = userEvent.setup()
    const input = await screen.findByLabelText(/Trades per day/, {}, { timeout: 3000 })
    await user.clear(input)
    await user.type(input, '6')
    expect(screen.getByText(/^Looser than \d+: applies at midnight$/)).toBeInTheDocument()
    await user.clear(input)
    await user.type(input, '3')
    expect(screen.getByText(/^Stricter than \d+: applies now$/)).toBeInTheDocument()
  })

  it('shows the trade checklist with its score on a signal', async () => {
    renderAt('/insights/7', true)
    expect(await screen.findByRole('heading', { name: 'Trade checklist' })).toBeInTheDocument()
    expect(screen.getByText('No new money behind the move')).toBeInTheDocument()
    // list card and checklist panel
    expect(screen.getAllByText('Score 78')).toHaveLength(2)
  })

  it('shows found strategies with their unseen-months result and adopts one', async () => {
    adoptedNow = []
    renderAt('/strategies', true)
    const user = userEvent.setup()
    const bitcoin = await screen.findByRole('region', { name: 'Bitcoin' })
    expect(await within(bitcoin).findByText(/1 passed every check\./)).toBeVisible()
    // ADR-0147: the label comes with what such picks did afterwards; scalps have no record yet.
    expect(within(bitcoin).getByRole('complementary', { name: 'After picking' })).toHaveTextContent(
      /is not proof.*Nobody has measured yet/,
    )
    // ADR-0139: every strategy has its own name; one that lost is folded away.
    const falcon = within(bitcoin).getByRole('listitem', { name: 'Copper Falcon' })
    expect(within(falcon).getByText('+11.3R')).toBeVisible()
    expect(within(falcon).getByText('48 trades, 54% won')).toBeVisible()
    expect(within(bitcoin).getByText('1 lost money on new data')).toBeVisible()
    await user.click(within(falcon).getByText('Copper Falcon'))
    expect(within(falcon).getByText(/dips to the 9-candle average/)).toBeVisible()
    // the result at what a strategy trade really risks, not at the limit in Settings
    expect(within(falcon).getByText(/of the balance at 1\.5% risk per trade/)).toBeInTheDocument()
    await user.click(within(falcon).getByRole('button', { name: 'Review and adopt' }))
    // U07: adopting needs a review step; the review names the never-seen sample.
    expect(screen.getByRole('region', { name: 'Review before adopting' })).toHaveTextContent(
      /trades in the never-seen months/,
    )
    await user.click(screen.getByRole('button', { name: 'Adopt now' }))
    const inUse = await screen.findByRole('region', { name: 'Copper Falcon in use' })
    expect(within(inUse).getByRole('button', { name: 'Stop using' })).toBeVisible()
    expect(
      await within(inUse).findByText(/75% won \(3 of 4 trades\), \+\$6\.40 after fees\./),
    ).toBeVisible()
    expect(within(inUse).getByText(/No signal on the last 15m candle/)).toBeVisible()
    expect(screen.queryByRole('listitem', { name: 'Copper Falcon' })).not.toBeInTheDocument()
  })

  it('shows only swing strategies under Swing', async () => {
    adoptedNow = []
    renderAt('/strategies', true)
    const user = userEvent.setup()
    await screen.findByRole('listitem', { name: 'Copper Falcon' })
    await user.click(screen.getByRole('tab', { name: 'Swing' }))
    const bitcoin = await screen.findByRole('region', { name: 'Bitcoin' })
    expect(await within(bitcoin).findByText(/Not searched yet/)).toBeVisible()
    expect(screen.queryByText('Copper Falcon')).not.toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Find new swing strategies' })).toBeEnabled()
  })

  it('runs a what-if backtest and shows the result after fees', async () => {
    renderAt('/strategies', true)
    const user = userEvent.setup()
    expect(await screen.findByRole('heading', { name: 'Strategies' })).toBeVisible()
    await user.click(screen.getByRole('tab', { name: 'Test my rules' }))
    expect(await screen.findByText('No runs yet. Your first one appears here.')).toBeVisible()
    await user.click(await screen.findByText(/What if/))
    const trail = await screen.findByLabelText(/Trailing stop distance/)
    expect(trail).toHaveAttribute('placeholder', '2')
    await user.type(trail, '3')
    await user.click(screen.getByRole('button', { name: 'Run backtest' }))

    expect(
      await screen.findByText(
        'Made $10.00 (+0.1%) on $10,000.00 over 2 trades, after $40.00 in fees.',
      ),
    ).toBeVisible()
    expect(screen.getByText(/Fees took 80% of the profit before fees/)).toBeVisible()
    expect(screen.getByText('+0.10R')).toBeVisible()
    expect(screen.getByText('Not enough room before the next price barrier')).toBeVisible()
    expect(screen.getByText(/with what-if changes/)).toBeVisible()
    expect(screen.getByTestId('equity-chart')).toBeInTheDocument()
    expect(screen.getByText('Rules used (version cb34240f)')).toBeInTheDocument()
  })

  it('says why a backtest could not run', async () => {
    renderAt('/strategies', true)
    const user = userEvent.setup()
    await user.click(await screen.findByRole('tab', { name: 'Test my rules' }))
    await user.click(await screen.findByRole('button', { name: 'Run backtest' }))
    expect(await screen.findByRole('alert')).toHaveTextContent(
      'Only 10 15m candles are stored for BTCUSD.',
    )
  })

  it('rounds the Markets card prices to the tick size', async () => {
    renderAt('/markets', true)
    expect(await screen.findByText('46,460.5')).toBeInTheDocument()
  })
})

it('withholds distances on stale quotes and warns without asserting a fill', () => {
  const trade: Trade = { ...TRADES[0], status: 'OPEN', plan: null }
  const { rerender } = render(<ExecutionStrip trade={trade} last={null} />)
  expect(screen.getByText('Live distance unavailable')).toBeInTheDocument()
  rerender(<ExecutionStrip trade={trade} last={94999} />)
  expect(screen.getByText(/verify execution in Positions/)).toBeInTheDocument()
  rerender(<ExecutionStrip trade={{ ...trade, status: 'WAITING_FOR_ENTRY' }} last={95000} />)
  expect(screen.getByText('Waiting for entry')).toBeInTheDocument()
  expect(screen.queryByText(/verify execution/)).not.toBeInTheDocument()
})

it('keeps a suggested read distinct from a blocked request and a provider error', () => {
  const declined = { ...DETAIL, summary: { ...SIGNAL, skipReason: 'AI_UNAVAILABLE' } }
  expect(requestEvidence({ ...declined, ai: null, skipDetail: 'AI_BUDGET_EXHAUSTED: limit' })).toBe(
    'The app did not send the AI request',
  )
  expect(requestEvidence({ ...declined, skipDetail: 'AI_ERROR: Claude API error 400' })).toBe(
    'Claude refused the AI request',
  )
  expect(requestEvidence({ ...declined, skipDetail: 'AI_UNREACHABLE: timeout' })).toContain(
    'no usable answer',
  )
  expect(requestEvidence({ ...DETAIL, ai: null })).toBe('AI not asked')
})
