import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen } from '@testing-library/react'
import { MemoryRouter, Route, Routes } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import * as api from '../api/autopilotApi'
import type { Trade } from '../api/autopilotTypes'
import { ApiError } from '../api/http'
import * as journalApi from '../api/journalApi'
import * as marketApi from '../api/marketApi'
import * as reportsApi from '../api/reportsApi'
import * as reviewApi from '../api/tradeReviewApi'
import { LivePricesContext } from '../hooks/livePricesContext'
import { TradePage } from './TradePage'

// The chart library needs a real canvas; what is drawn is not the subject here.
vi.mock('../components/CandleChart', () => ({ CandleChart: () => <div data-testid="chart" /> }))

/** A finished trade that won. */
const CLOSED = {
  id: 45,
  decisionId: 9,
  symbol: 'BTCUSD',
  direction: 'LONG',
  status: 'CLOSED',
  contracts: 10,
  filledContracts: 10,
  plannedEntry: '100',
  entryPrice: '100',
  exitPrice: '101',
  stopPrice: '99',
  takeProfitPrice: '102',
  pnl: '5',
  fees: '0.1',
  riskPct: '1',
  riskAmount: '4',
  exitReason: 'TAKE_PROFIT',
  createdAt: '2026-12-20T10:00:00Z',
  openedAt: '2026-12-20T10:01:00Z',
  closedAt: '2026-12-20T11:00:00Z',
  plan: null,
} as unknown as Trade

/** Opens a trade's address. */
function open(address: string) {
  render(
    <QueryClientProvider
      client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}
    >
      <MemoryRouter initialEntries={[address]}>
        <LivePricesContext.Provider
          value={{ book: {}, status: undefined, connection: 'open', loadError: null }}
        >
          <Routes>
            <Route path="/positions/:tradeId" element={<TradePage />} />
          </Routes>
        </LivePricesContext.Provider>
      </MemoryRouter>
    </QueryClientProvider>,
  )
}

describe('TradePage (ADR-0171)', () => {
  beforeEach(() => {
    vi.spyOn(marketApi, 'fetchInstruments').mockResolvedValue([])
    vi.spyOn(marketApi, 'fetchCandles').mockResolvedValue([])
    vi.spyOn(reportsApi, 'fetchDayReplay').mockReturnValue(new Promise(() => {}))
    vi.spyOn(journalApi, 'fetchTradeNotes').mockResolvedValue([])
    vi.spyOn(reviewApi, 'fetchTradeReviews').mockReturnValue(new Promise(() => {}))
  })
  afterEach(() => vi.restoreAllMocks())

  it('shows a finished trade with its result, steps and note', async () => {
    const spy = vi.spyOn(api, 'fetchTrade').mockResolvedValue({
      trade: CLOSED,
      events: [{ type: 'FILLED', detail: 'at 100', at: '2026-12-20T10:01:00Z' }],
    })
    open('/positions/45')
    expect(
      await screen.findByRole('heading', { name: 'Bitcoin trade #45', level: 1 }),
    ).toBeInTheDocument()
    expect(screen.getByText('+$5.00')).toBeInTheDocument()
    expect(screen.getByText(/Entry filled/)).toBeInTheDocument()
    expect(await screen.findByRole('button', { name: 'Save note' })).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Close trade' })).not.toBeInTheDocument()
    expect(spy).toHaveBeenCalledWith(45)
  })

  it('shows a running trade with its live chart and the button to close it', async () => {
    vi.spyOn(api, 'fetchTrade').mockResolvedValue({
      trade: { ...CLOSED, status: 'OPEN', exitPrice: null, pnl: null, closedAt: null },
      events: [],
    })
    open('/positions/45')
    expect(await screen.findByRole('button', { name: 'Close trade' })).toBeInTheDocument()
    expect(screen.getByTestId('chart')).toBeInTheDocument()
  })

  it('says so when there is no such trade', async () => {
    vi.spyOn(api, 'fetchTrade').mockRejectedValue(new ApiError(404, 'No such trade'))
    open('/positions/999')
    expect(await screen.findByText('There is no trade with this number.')).toBeInTheDocument()
  })

  it('does not ask the server for an address that is not a number', async () => {
    const spy = vi.spyOn(api, 'fetchTrade')
    open('/positions/abc')
    expect(await screen.findByText('There is no trade with this number.')).toBeInTheDocument()
    expect(spy).not.toHaveBeenCalled()
  })
})
