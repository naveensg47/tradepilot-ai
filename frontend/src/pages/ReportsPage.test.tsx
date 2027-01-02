import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { ApiError } from '../api/http'
import * as api from '../api/reportsApi'
import * as venueApi from '../api/venueApi'
import type {
  ExecutionQualityReport,
  GoLiveReadiness,
  MapReplayReport,
  OpportunityFunnel,
  PerformanceReport,
  WhatIfReport,
} from '../api/reportsTypes'
import { ReportsPage } from './ReportsPage'

const report: PerformanceReport = {
  since: null,
  trades: 5,
  wins: 2,
  losses: 3,
  winRatePct: 40,
  netPnl: 20,
  fees: 2.5,
  averageWin: 25,
  averageLoss: -10,
  expectancy: 4,
  expectancyR: 0.4,
  profitFactor: 1.67,
  bestTrade: 30,
  worstTrade: -15,
  maxDrawdown: 20,
  maxDrawdownPct: 1.92,
  longestWinStreak: 1,
  longestLossStreak: 2,
  currentStreak: -2,
  bySymbol: [{ symbol: 'BTCUSD', trades: 3, winRatePct: 33.3, netPnl: 15, expectancy: 5 }],
  bySide: [
    { key: 'LONG', trades: 3, wins: 2, winRatePct: 66.7, netPnl: 45, expectancy: 15 },
    { key: 'SHORT', trades: 2, wins: 0, winRatePct: 0, netPnl: -25, expectancy: -12.5 },
  ],
  byMarketKind: [
    { key: 'TRENDING_UP', trades: 2, wins: 2, winRatePct: 100, netPnl: 50, expectancy: 25 },
    { key: 'RANGING', trades: 2, wins: 0, winRatePct: 0, netPnl: -15, expectancy: -7.5 },
    { key: 'UNKNOWN', trades: 1, wins: 0, winRatePct: 0, netPnl: -15, expectancy: -15 },
  ],
  equityCurve: [
    { at: '2026-12-01T01:00:00Z', tradeId: 1, cumulativePnl: 30 },
    { at: '2026-12-01T02:00:00Z', tradeId: 2, cumulativePnl: 20 },
  ],
  discipline: { blockedByRules: 7, tradesPastARule: 0, safetyStops: 1, mismatches: 0 },
}

const notReady: GoLiveReadiness = {
  ready: false,
  tradingSince: '2026-12-10T00:00:00Z',
  checks: [
    {
      key: 'TIME',
      title: 'Traded long enough',
      result: 'NOT_YET',
      detail: '4 of 28 days on the testnet',
    },
    {
      key: 'EXPECTANCY',
      title: 'Makes money after fees',
      result: 'PASS',
      detail: 'Average result per trade +$4.00 after fees',
    },
  ],
}

const execution: ExecutionQualityReport = {
  since: null,
  sent: 6,
  rejected: 1,
  filled: 4,
  unfilled: 1,
  pending: 0,
  fillRatePct: 80,
  averageSlippageR: 0.05,
  betterOrEqualPct: 50,
  signalToSendMedianSeconds: 2,
  signalToSendP90Seconds: 9,
  sendToFillMedianSeconds: 3,
  sendToFillP90Seconds: 400,
  totalFees: 1.2,
  averageFeesR: 0.08,
  topRejectReasons: [{ reason: 'insufficient_margin', count: 1 }],
  bySymbol: [
    {
      key: 'XAUTUSD',
      sent: 6,
      filled: 4,
      unfilled: 1,
      rejected: 1,
      fillRatePct: 80,
      averageSlippagePoints: 0.3,
      medianSlippagePoints: 0.25,
      worstSlippagePoints: 1.1,
      averageSlippageR: 0.05,
    },
  ],
  bySource: [],
  recent: [],
}

const funnel: OpportunityFunnel = {
  since: null,
  steps: [
    { key: 'READS', label: 'AI reads', total: 40, bySymbol: {} },
    { key: 'IDEAS', label: 'Trade-map ideas', total: 60, bySymbol: {} },
    { key: 'TRIGGERED', label: 'Ideas that reached their trigger', total: 6, bySymbol: {} },
    { key: 'SENT', label: 'Orders sent', total: 5, bySymbol: {} },
  ],
  ideaEnds: [{ key: 'REPLACED', count: 30 }],
  firedButSkipped: [],
  readSkips: [],
  vetoes: [{ key: 'SHARED_RISK', count: 2 }],
}

const replay: MapReplayReport = {
  since: '2026-12-07T00:00:00Z',
  ranAt: '2026-12-14T00:00:00Z',
  days: 7,
  windows: [
    {
      window: 'AS_LIVED',
      ideas: 18,
      noData: 0,
      notTriggered: 4,
      stoppedFirst: 6,
      chased: 0,
      stillOpen: 0,
      tp1Rule: {
        trades: 8,
        wins: 3,
        winRatePct: 37.5,
        averageR: -0.99,
        lowR: null,
        highR: null,
        totalR: -7.95,
        netPointsBySymbol: {},
      },
      planRule: {
        trades: 8,
        wins: 2,
        winRatePct: 25,
        averageR: -0.94,
        lowR: null,
        highR: null,
        totalR: -7.51,
        netPointsBySymbol: {},
      },
    },
  ],
  bySymbol: [
    { key: 'XAUTUSD', ideas: 18, trades: 8, winRatePct: 25, averageR: -0.94, totalR: -7.51 },
  ],
  bySetup: [],
  byConviction: [],
  byLiveEnd: [],
  timeStopMinutes: 120,
  maxHoldHours: 24,
}

/** Renders the page with a fresh query cache. */
function renderPage() {
  render(
    <QueryClientProvider
      client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}
    >
      <MemoryRouter>
        <ReportsPage />
      </MemoryRouter>
    </QueryClientProvider>,
  )
}

const whatIf: WhatIfReport = {
  since: '2026-12-07T00:00:00Z',
  days: 7,
  finishedCalls: 18,
  openCalls: 2,
  missedCalls: 4,
  minCalls: 8,
  scenarios: [
    {
      key: 'every',
      label: 'Every call',
      group: 'overall',
      calls: 18,
      wins: 10,
      losses: 8,
      winRatePct: 55.6,
      totalR: 3.2,
      averageR: 0.18,
      maxDrawdownR: 2,
      estimate: false,
    },
    {
      key: 'symbol-xautusd',
      label: 'XAUTUSD only',
      group: 'instrument',
      calls: 9,
      wins: 6,
      losses: 3,
      winRatePct: 66.7,
      totalR: 4.1,
      averageR: 0.46,
      maxDrawdownR: 1,
      estimate: false,
    },
  ],
  findings: [
    'XAUTUSD only averaged +0.46 R a call over 9 calls, against -0.10 R for BTCUSD only (9 calls).',
  ],
}

/** The app trading on one Delta account. */
function onAccount(venue: venueApi.Venue): venueApi.VenueInfo {
  return {
    venue,
    testnet: venue === 'TESTNET',
    testnetKey: true,
    liveKey: true,
    liveAllowed: true,
    openTrades: 0,
    blocker: null,
    balance: null,
  }
}

describe('ReportsPage', () => {
  beforeEach(() => {
    vi.spyOn(api, 'fetchExecution').mockResolvedValue(execution)
    vi.spyOn(api, 'fetchFunnel').mockResolvedValue(funnel)
    vi.spyOn(api, 'fetchCloseTrace').mockResolvedValue([])
    vi.spyOn(venueApi, 'fetchVenue').mockResolvedValue(onAccount('TESTNET'))
  })
  afterEach(() => vi.restoreAllMocks())

  it('shows the funnel with its biggest drop and the order quality', async () => {
    vi.spyOn(api, 'fetchPerformance').mockResolvedValue(report)
    vi.spyOn(api, 'fetchGoLive').mockResolvedValue(notReady)
    vi.spyOn(api, 'fetchWhatIf').mockResolvedValue(whatIf)
    renderPage()

    expect(
      await screen.findByText(/Most are lost before “Ideas that reached their trigger”/),
    ).toBeTruthy()
    expect(screen.getByText('Replaced by a newer idea')).toBeTruthy()
    expect(screen.getByText('Shared risk')).toBeTruthy()
    expect((await screen.findAllByText('80%')).length).toBe(2)
    expect(screen.getByText('−0.05 R')).toBeTruthy()
    expect(screen.getByText('0.25 worse')).toBeTruthy()
    expect(screen.getByText(/insufficient_margin/)).toBeTruthy()
  })

  it('runs the trade-map replay on demand and says when one is already running', async () => {
    vi.spyOn(api, 'fetchPerformance').mockResolvedValue(report)
    vi.spyOn(api, 'fetchGoLive').mockResolvedValue(notReady)
    vi.spyOn(api, 'fetchWhatIf').mockResolvedValue(whatIf)
    const run = vi
      .spyOn(api, 'runMapReplay')
      .mockRejectedValueOnce(new ApiError(409, 'busy', null))
      .mockResolvedValueOnce(replay)
    renderPage()

    const tabs = screen.getByRole('tablist', { name: 'Replay days' })
    await userEvent.click(within(tabs).getByRole('tab', { name: '14 days' }))
    await userEvent.click(screen.getByRole('button', { name: 'Run replay' }))
    expect(await screen.findByText(/already running/)).toBeTruthy()

    await userEvent.click(screen.getByRole('button', { name: 'Run replay' }))
    expect(await screen.findByText('As it happened')).toBeTruthy()
    expect(screen.getByText('−7.95 R')).toBeTruthy()
    expect(run).toHaveBeenCalledWith(14)
  })

  it('shows the what-if findings and tables, and switches days', async () => {
    vi.spyOn(api, 'fetchPerformance').mockResolvedValue(report)
    vi.spyOn(api, 'fetchGoLive').mockResolvedValue(notReady)
    const fetch = vi.spyOn(api, 'fetchWhatIf').mockResolvedValue(whatIf)
    renderPage()

    expect(await screen.findByText(/Gold only averaged \+0.46 R/)).toBeTruthy()
    expect(screen.getByText('Gold only')).toBeTruthy()
    expect(screen.getByText('+3.20 R')).toBeTruthy()
    expect(screen.getByText(/Proposals only/)).toBeTruthy()
    const whatIfTabs = screen.getByRole('tablist', { name: 'What-if days' })
    await userEvent.click(within(whatIfTabs).getByRole('tab', { name: '30 days' }))
    expect(fetch).toHaveBeenCalledWith(7)
    expect(fetch).toHaveBeenCalledWith(30)
  })

  it('inspects drawdown from the period peak using the slider', async () => {
    vi.spyOn(api, 'fetchPerformance').mockResolvedValue(report)
    vi.spyOn(api, 'fetchGoLive').mockResolvedValue(notReady)
    vi.spyOn(api, 'fetchWhatIf').mockResolvedValue(whatIf)
    renderPage()
    const user = userEvent.setup()
    await user.click(await screen.findByRole('button', { name: 'Drawdown' }))
    const slider = screen.getByRole('slider', { name: 'Inspect closed trade' })
    expect(slider.getAttribute('aria-valuetext')).toMatch(/Trade #2.*−[$]10[.]00/)
    fireEvent.change(slider, { target: { value: '0' } })
    expect(slider.getAttribute('aria-valuetext')).toMatch(/Trade #1.*[$]0[.]00/)
  })

  it('shows the key numbers, discipline record and go-live checks', async () => {
    vi.spyOn(api, 'fetchPerformance').mockResolvedValue(report)
    vi.spyOn(api, 'fetchGoLive').mockResolvedValue(notReady)
    vi.spyOn(api, 'fetchWhatIf').mockResolvedValue(whatIf)
    renderPage()

    expect(await screen.findByText('40%')).toBeTruthy()
    expect(screen.getByText(/Instrument counts or net results disagree/)).toBeTruthy()
    expect(screen.getByText('1.67')).toBeTruthy()
    expect(screen.getByText('Healthy')).toBeTruthy()
    expect(screen.getByText('2 losses in a row')).toBeTruthy()
    expect(screen.getByText('✓ No trade skipped its safety check')).toBeTruthy()
    expect(await screen.findByText('Not ready for real money yet')).toBeTruthy()
    expect(screen.getByText('4 of 28 days on the testnet')).toBeTruthy()
  })

  it('splits results into buys vs sells and by kind of market (U08)', async () => {
    vi.spyOn(api, 'fetchPerformance').mockResolvedValue(report)
    vi.spyOn(api, 'fetchGoLive').mockResolvedValue(notReady)
    vi.spyOn(api, 'fetchWhatIf').mockResolvedValue(whatIf)
    renderPage()

    const sides = await screen.findByRole('region', { name: 'Buys vs sells' })
    expect(within(sides).getByText('Buys')).toBeTruthy()
    expect(within(sides).getByText('Sells')).toBeTruthy()
    expect(within(sides).getByText('67%')).toBeTruthy()
    const kinds = screen.getByRole('region', { name: 'By kind of market' })
    expect(within(kinds).getByText('Trending up')).toBeTruthy()
    expect(within(kinds).getByText('Sideways')).toBeTruthy()
    expect(within(kinds).getByText('Not recorded')).toBeTruthy()
    expect(within(kinds).queryByText(/do not add up/)).toBeNull()
  })

  it('warns when a split does not add up to the total, and hides splits an old server lacks', async () => {
    vi.spyOn(api, 'fetchPerformance').mockResolvedValue({
      ...report,
      bySide: [{ key: 'LONG', trades: 1, wins: 1, winRatePct: 100, netPnl: 5, expectancy: 5 }],
      byMarketKind: undefined,
    })
    vi.spyOn(api, 'fetchGoLive').mockResolvedValue(notReady)
    vi.spyOn(api, 'fetchWhatIf').mockResolvedValue(whatIf)
    renderPage()

    const sides = await screen.findByRole('region', { name: 'Buys vs sells' })
    expect(screen.getByText('Market kind breakdown unavailable.')).toBeTruthy()
    expect(within(sides).getByText(/do not add up to the 5 trades/)).toBeTruthy()
    expect(screen.queryByRole('region', { name: 'By kind of market' })).toBeNull()
  })

  it('starts with the account in use and never asks for both (ADR-0153)', async () => {
    vi.spyOn(venueApi, 'fetchVenue').mockResolvedValue(onAccount('LIVE'))
    const fetch = vi.spyOn(api, 'fetchPerformance').mockResolvedValue(report)
    vi.spyOn(api, 'fetchGoLive').mockResolvedValue(notReady)
    vi.spyOn(api, 'fetchWhatIf').mockResolvedValue(whatIf)
    renderPage()

    expect(await screen.findByText(/real-money trades never count here/)).toBeTruthy()
    await waitFor(() => expect(fetch).toHaveBeenCalledWith('month', 'LIVE'))
    await userEvent.click(screen.getByRole('button', { name: 'Testnet' }))

    await waitFor(() => expect(api.fetchFunnel).toHaveBeenLastCalledWith('month', 'TESTNET'))
    expect(api.fetchExecution).toHaveBeenLastCalledWith('month', 'TESTNET')
    expect(fetch.mock.calls).toEqual([
      ['month', 'LIVE'],
      ['month', 'TESTNET'],
    ])
  })

  it('switches the period', async () => {
    const fetch = vi.spyOn(api, 'fetchPerformance').mockResolvedValue(report)
    vi.spyOn(api, 'fetchGoLive').mockResolvedValue(notReady)
    vi.spyOn(api, 'fetchWhatIf').mockResolvedValue(whatIf)
    renderPage()

    await userEvent.click(screen.getByRole('tab', { name: 'All time' }))

    expect(fetch).toHaveBeenCalledWith('month', 'TESTNET')
    expect(fetch).toHaveBeenCalledWith('all', 'TESTNET')
  })

  it('says paper mode sends no orders and keeps unknown fees unknown (R10)', async () => {
    vi.spyOn(api, 'fetchPerformance').mockResolvedValue({
      ...report,
      mode: 'PAPER',
      feesUnknown: 2,
    })
    vi.spyOn(api, 'fetchGoLive').mockResolvedValue(notReady)
    vi.spyOn(api, 'fetchWhatIf').mockResolvedValue(whatIf)
    vi.spyOn(api, 'fetchExecution').mockResolvedValue({
      ...execution,
      sent: 0,
      mode: 'PAPER',
      ordersApplicable: false,
    })
    renderPage()

    expect(await screen.findByText(/You are in paper mode/)).toBeTruthy()
    expect(screen.getByText('Not known for 2 trades')).toBeTruthy()
    expect(await screen.findByText(/Not applicable: in paper mode/)).toBeTruthy()
  })

  it('links entries filled now from orders sent earlier (R10)', async () => {
    vi.spyOn(api, 'fetchPerformance').mockResolvedValue(report)
    vi.spyOn(api, 'fetchGoLive').mockResolvedValue(notReady)
    vi.spyOn(api, 'fetchWhatIf').mockResolvedValue(whatIf)
    vi.spyOn(api, 'fetchExecution').mockResolvedValue({
      ...execution,
      mode: 'EXCHANGE',
      ordersApplicable: true,
      filledFromEarlier: 1,
      feesUnknown: 1,
    })
    renderPage()

    expect(await screen.findByText(/1 entry sent before this period filled during it/)).toBeTruthy()
    expect(screen.getByText(/fees unknown for 1 closed trade, not counted as zero/)).toBeTruthy()
  })
})
