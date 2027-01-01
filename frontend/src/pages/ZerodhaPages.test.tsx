import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { fireEvent, render, screen, within } from '@testing-library/react'
import type { ReactNode } from 'react'
import { MemoryRouter } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import * as api from '../api/indexesApi'
import type { IndexSummary, IndexTally, IndexTrade } from '../api/indexesTypes'
import { indexState, indexTrade } from '../test/indexes'
import { IndexChartsPage } from './IndexChartsPage'
import { IndexOptionsPage } from './IndexOptionsPage'
import { IndexResultsPage } from './IndexResultsPage'
import { IndexTradesPage } from './IndexTradesPage'
import { ZerodhaHomePage } from './ZerodhaHomePage'

// The chart library draws on a canvas, which the test browser does not have.
vi.mock('../components/CandleChart', () => ({
  CandleChart: ({ levels = [] }: { levels?: { title: string }[] }) => (
    <div data-testid="chart">{levels.map((l) => l.title).join(', ')}</div>
  ),
}))

const NONE: IndexTally = { trades: 0, won: 0, netRupees: 0, chargesRupees: 0 }
const SUMMARY: IndexSummary = {
  types: [
    {
      type: 'SCALP',
      strategy: 'Breakout scalp',
      pastTest: 'Lost 1% per trade.',
      on: true,
      open: 1,
      today: { trades: 3, won: 1, netRupees: -450, chargesRupees: 180 },
      total: { trades: 40, won: 16, netRupees: -2100, chargesRupees: 2400 },
    },
    {
      type: 'INTRADAY',
      strategy: null,
      pastTest: 'Nothing worked.',
      on: false,
      open: 0,
      today: NONE,
      total: NONE,
    },
    {
      type: 'SWING',
      strategy: 'Daily breakout',
      pastTest: 'Made a little.',
      on: true,
      open: 1,
      today: NONE,
      total: NONE,
    },
  ],
  days: [],
}

/** A trade that ended today. */
const ended = (changes: Partial<IndexTrade>) =>
  indexTrade({
    state: 'CLOSED',
    openedAt: '2027-01-04T04:30:00Z',
    closedAt: new Date().toISOString(),
    exitReason: 'STOP',
    ...changes,
  })

/** Shows a page at an address. */
function show(page: ReactNode, address = '/') {
  render(
    <QueryClientProvider
      client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}
    >
      <MemoryRouter initialEntries={[address]}>{page}</MemoryRouter>
    </QueryClientProvider>,
  )
}

beforeEach(() => {
  vi.spyOn(api, 'fetchIndexState').mockImplementation(async (market) =>
    indexState(market === 'SENSEX' ? { market, name: 'Sensex', last: 82228 } : {}),
  )
  vi.spyOn(api, 'fetchIndexCandles').mockImplementation(async (market, interval) => ({
    market,
    interval,
    at: '2027-01-04T05:00:00Z',
    candles: [0, 1].map((i) => ({
      time: 1798953300 + i * 300,
      open: 25270,
      high: 25290,
      low: 25260,
      close: 25275 + i,
    })),
  }))
  vi.spyOn(api, 'fetchIndexTrades').mockResolvedValue([indexTrade()])
  vi.spyOn(api, 'fetchIndexSummary').mockResolvedValue(SUMMARY)
  vi.spyOn(api, 'fetchIndexBreadth').mockResolvedValue({
    at: '2027-01-04T05:00:00Z',
    sectors: [{ name: 'Banks', last: 62838, changePct: -0.19, at: '2027-01-04T05:00:00Z' }],
    shares: [{ name: 'Axis Bank', last: 1423, changePct: 1.53, at: '2027-01-04T05:00:00Z' }],
  })
  vi.spyOn(api, 'fetchIndexes').mockResolvedValue({ enabled: true, markets: [], suggestions: [] })
  vi.spyOn(api, 'fetchOptionChain').mockResolvedValue({
    market: 'NIFTY50',
    spot: 25275,
    at: '2027-01-04T05:00:00Z',
    expiry: '2027-01-05',
    vix: 13.4,
    lotSize: 65,
    estimated: true,
    strikes: [
      { strike: 25250, call: 110, put: 80, callDayLoss: 1900, putDayLoss: 1850 },
      { strike: 25300, call: 85, put: 105, callDayLoss: 1800, putDayLoss: 1750 },
    ],
  })
})
afterEach(() => vi.restoreAllMocks())

describe('Zerodha Home', () => {
  it('shows both indexes, today’s result, the running trade and the sectors', async () => {
    show(<ZerodhaHomePage />)
    expect(await screen.findByRole('region', { name: 'Nifty 50' })).toHaveTextContent('25,275')
    expect(await screen.findByRole('region', { name: 'Sensex' })).toHaveTextContent('82,228')
    expect(await screen.findByText('1 of 3 won, after charges')).toBeInTheDocument()
    expect(screen.getByText('1 trade, if ended now')).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Scalp trades' })).toHaveTextContent(
      'you aim for 10 to 20 a day',
    )
    expect(await screen.findByText('1 of 2 are up since the previous close.')).toBeInTheDocument()
  })

  it('says what could not be loaded instead of showing zero', async () => {
    vi.spyOn(api, 'fetchIndexTrades').mockRejectedValue(new Error('down'))
    vi.spyOn(api, 'fetchIndexSummary').mockRejectedValue(new Error('down'))
    show(<ZerodhaHomePage />)
    expect(await screen.findByText(/Could not load the results/)).toBeInTheDocument()
    expect(await screen.findByText(/Could not load the trades/)).toBeInTheDocument()
    expect(screen.queryByText('₹0')).not.toBeInTheDocument()
  })
})

describe('Zerodha Charts', () => {
  it('draws the running trade with the key prices, and only the trade without them', async () => {
    show(<IndexChartsPage />)
    const chart = await screen.findByTestId('chart')
    await screen.findByText('Breakout scalp.')
    expect(chart).toHaveTextContent('Entry (scalp), Stop-loss, Target, Yesterday high')
    fireEvent.click(screen.getByRole('button', { name: 'Key prices' }))
    expect(chart).toHaveTextContent(/^Entry \(scalp\), Stop-loss, Target$/)
  })

  it('opens the index of its address and loads the chosen candle size', async () => {
    show(<IndexChartsPage />, '/?market=SENSEX')
    expect(await screen.findByText('No Sensex trade yet.')).toBeInTheDocument()
    fireEvent.click(screen.getByRole('button', { name: '1D' }))
    expect(api.fetchIndexCandles).toHaveBeenCalledWith('SENSEX', '1d')
  })
})

describe('Zerodha Options', () => {
  it('says the prices are worked out, and what the chosen option needs', async () => {
    show(<IndexOptionsPage />)
    expect(await screen.findByText(/not real quotes/)).toBeInTheDocument()
    const chosen = screen.getByRole('region', { name: 'Chosen option' })
    // 25,275 is as near to both strikes; the first one is taken.
    expect(chosen).toHaveTextContent('Buying one 25,250 call')
    fireEvent.click(screen.getByRole('button', { name: '25,300 put' }))
    expect(chosen).toHaveTextContent('Buying one 25,300 put')
    expect(chosen).toHaveTextContent('You pay, and can lose₹6,825')
    expect(chosen).toHaveTextContent('Break-even at the end25,195')
    expect(chosen).toHaveTextContent('−80 points')
  })
})

describe('Zerodha Trades', () => {
  it('shows the rule, its test on past prices and the trades of the type', async () => {
    show(<IndexTradesPage type="SCALP" />)
    const rule = await screen.findByRole('region', { name: 'Rule: Breakout scalp' })
    expect(rule).toHaveTextContent('Lost 1% per trade.')
    expect(rule).toHaveTextContent('40%')
    expect(api.fetchIndexTrades).toHaveBeenCalledWith({ type: 'SCALP' })
    const live = await screen.findByRole('region', { name: 'Running and waiting' })
    expect(live).toHaveTextContent('Buy 25,300 call')
    expect(live).toHaveTextContent('Option prices are worked out')
  })

  it('says when a type has no rule', async () => {
    show(<IndexTradesPage type="INTRADAY" />)
    expect(await screen.findByText('No intraday rule in use')).toBeInTheDocument()
  })
})

describe('Zerodha Results', () => {
  it('adds up ended trades in total and per type', async () => {
    vi.spyOn(api, 'fetchIndexTrades').mockResolvedValue([
      indexTrade(),
      ended({ id: 'P2', netRupees: -700 }),
      ended({
        id: 'P3',
        netRupees: 1000,
        market: 'SENSEX',
        type: 'SWING',
        strategy: 'Daily breakout',
        exitReason: 'TARGET',
      }),
    ])
    show(<IndexResultsPage />)
    expect(await screen.findByText(/Only 2 trades so far/)).toBeInTheDocument()
    expect(screen.getAllByText('+₹300').length).toBeGreaterThan(0)
    const types = within(screen.getByRole('region', { name: 'By rule' }))
    expect(await types.findByRole('row', { name: /^Scalp/ })).toHaveTextContent('−₹700')
    expect(types.getByRole('row', { name: /^Swing: Daily breakout/ })).toHaveTextContent('+₹1,000')
  })

  it('counts a trade by the day it ended, not the day it began', async () => {
    const old = new Date(Date.now() - 40 * 86_400_000).toISOString()
    vi.spyOn(api, 'fetchIndexTrades').mockResolvedValue([
      ended({ id: 'F1', openedAt: old, netRupees: 800 }),
      ended({ id: 'F2', openedAt: old, closedAt: old, netRupees: 5000 }),
    ])
    show(<IndexResultsPage />)
    expect(await screen.findByText(/Only 1 trade so far/)).toBeInTheDocument()
  })

  it('says when nothing has ended', async () => {
    show(<IndexResultsPage />)
    expect(await screen.findByText(/No paper trade ended in this period/)).toBeInTheDocument()
  })
})
