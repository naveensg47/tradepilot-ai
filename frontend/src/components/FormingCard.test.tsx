import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen } from '@testing-library/react'
import { MemoryRouter } from 'react-router'
import { afterEach, expect, it, vi } from 'vitest'
import type { Trade } from '../api/autopilotTypes'
import * as api from '../api/formingApi'
import type { Venue } from '../api/venueApi'
import { FormingCard } from './FormingCard'

const TREND: api.FormingTrade = {
  symbol: 'BTCUSD',
  name: '5-day breakout',
  rule: null,
  style: 'SWING',
  timeframe: '1h',
  closesAt: '2027-01-04T13:00:00Z',
  direction: 'SHORT',
  priceNow: 47000,
  start: 46500,
  stop: 47500,
  target: 44500,
  practice: false,
}
const PRACTICE: api.FormingTrade = {
  ...TREND,
  symbol: 'XAUTUSD',
  name: 'Amber Fox',
  rule: 'Breakout',
  style: 'INTRADAY',
  timeframe: '15m',
  direction: 'LONG',
  priceNow: 3500,
  start: 3510,
  stop: 3500,
  target: 3530,
  practice: true,
}

afterEach(() => vi.restoreAllMocks())

/** Shows the card with bitcoin at 47,000 and gold's price not known yet. */
function show(forming: Partial<api.Forming>, venue: Venue = 'TESTNET', active: Trade[] = []) {
  vi.spyOn(api, 'fetchForming').mockResolvedValue({
    at: '2027-01-04T12:30:00Z',
    watched: 4,
    trades: [],
    ...forming,
  })
  render(
    <QueryClientProvider
      client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}
    >
      <MemoryRouter>
        <FormingCard
          now={Date.parse('2027-01-04T12:30:00Z')}
          venue={venue}
          active={active}
          priceOf={(symbol) => (symbol === 'BTCUSD' ? 47000 : null)}
          tickOf={() => '0.5'}
        />
      </MemoryRouter>
    </QueryClientProvider>,
  )
}

it('says what starts each trade, how far it could go and where it stops', async () => {
  show({ trades: [PRACTICE, TREND] })

  expect(await screen.findByText(/Sells if the 1h candle closes below 46,500/)).toHaveTextContent(
    '(in 30 min)',
  )
  expect(screen.getByText('1.1% away')).toBeInTheDocument()
  expect(screen.getByText('44,500.0').closest('p')).toHaveTextContent(
    /2,000 points\. Stop 47,500\.0, 1,000 points/,
  )
  expect(screen.getByText(/Buys if the 15m candle closes above 3,510/)).toBeInTheDocument()
  expect(screen.getByText('0.3% away')).toBeInTheDocument()
  expect(screen.getByText('Practice, no order')).toBeInTheDocument()
})

it('says when a running trade may block it, and that nothing starts on the real account', async () => {
  show({ trades: [TREND] }, 'LIVE', [{ symbol: 'BTCUSD', status: 'OPEN' } as Trade])

  expect(await screen.findByText(/already running or waiting/)).toBeInTheDocument()
  expect(screen.getByText(/nothing starts on your real account/)).toBeInTheDocument()
})

it('tells a quiet market from a paused one', async () => {
  show({})
  expect(await screen.findByText('4 strategies are watching. None is near a trade.')).toBeVisible()
})

it('says when nothing is being watched', async () => {
  show({ watched: 0 })
  expect(await screen.findByText(/trading is paused or live prices are missing/)).toBeVisible()
})
