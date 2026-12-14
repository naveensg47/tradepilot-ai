import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router'
import { afterEach, describe, expect, it, vi } from 'vitest'
import * as api from '../api/reportsApi'
import type { GoLiveReadiness, PerformanceReport } from '../api/reportsTypes'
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

describe('ReportsPage', () => {
  afterEach(() => vi.restoreAllMocks())

  it('shows the key numbers, discipline record and go-live checks', async () => {
    vi.spyOn(api, 'fetchPerformance').mockResolvedValue(report)
    vi.spyOn(api, 'fetchGoLive').mockResolvedValue(notReady)
    renderPage()

    expect(await screen.findByText('40.0%')).toBeTruthy()
    expect(screen.getByText('1.67')).toBeTruthy()
    expect(screen.getByText('Healthy')).toBeTruthy()
    expect(screen.getByText('2 losses in a row')).toBeTruthy()
    expect(screen.getByText('✓ No trade skipped its safety check')).toBeTruthy()
    expect(await screen.findByText('Not ready for real money yet')).toBeTruthy()
    expect(screen.getByText('4 of 28 days on the testnet')).toBeTruthy()
  })

  it('switches the period', async () => {
    const fetch = vi.spyOn(api, 'fetchPerformance').mockResolvedValue(report)
    vi.spyOn(api, 'fetchGoLive').mockResolvedValue(notReady)
    renderPage()

    await userEvent.click(screen.getByRole('tab', { name: 'All time' }))

    expect(fetch).toHaveBeenCalledWith('month')
    expect(fetch).toHaveBeenCalledWith('all')
  })
})
