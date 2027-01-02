import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen } from '@testing-library/react'
import { MemoryRouter } from 'react-router'
import { afterEach, beforeEach, expect, it, vi } from 'vitest'
import * as autopilot from '../api/autopilotApi'
import type { Trade } from '../api/autopilotTypes'
import * as multiDay from '../api/multiDayApi'
import * as news from '../api/newsMoveApi'
import * as research from '../api/researchApi'
import type { Venue } from '../api/venueApi'
import { EarnersCard } from './EarnersCard'

const NEWS = {
  enabled: true,
  parkedItself: false,
  closed: 0,
  won: 0,
  money: 0,
  resultR: 0,
  parkAtR: 3,
  reviewAfter: 10,
  readings: [],
}

beforeEach(() => {
  vi.spyOn(autopilot, 'fetchCalendarEvents').mockResolvedValue([])
  vi.spyOn(news, 'fetchNewsMove').mockResolvedValue(NEWS)
  vi.spyOn(multiDay, 'fetchMultiDay').mockResolvedValue({
    enabled: true,
    maxOpen: 2,
    markets: [
      { symbol: 'BTCUSD', buyAbove: 50000, sellBelow: 46000, note: null },
      { symbol: 'XAUTUSD', buyAbove: 3600, sellBelow: 3500, note: null },
    ],
  })
  vi.spyOn(research, 'fetchStrategyRecords').mockResolvedValue([
    {
      name: '5-day breakout',
      source: 'FIXED_RULE',
      symbol: 'XAUTUSD',
      style: 'SWING',
      trades: 1,
      wins: 1,
      pnl: 2.5,
    },
  ])
})
afterEach(() => vi.restoreAllMocks())

/** Shows the card with gold's trend trade running. */
function show(venue: Venue) {
  const gold = {
    symbol: 'XAUTUSD',
    direction: 'SHORT',
    status: 'OPEN',
    strategy: { name: '5-day breakout' },
  } as Trade
  render(
    <QueryClientProvider
      client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}
    >
      <MemoryRouter>
        <EarnersCard
          now={Date.parse('2027-01-04T12:00:00Z')}
          venue={venue}
          active={[gold]}
          priceOf={() => 47000}
          tickOf={() => '0.5'}
        />
      </MemoryRouter>
    </QueryClientProvider>,
  )
}

it('shows what each rule waits for and what it made', async () => {
  show('TESTNET')
  expect(await screen.findByText(/sells below .*46,?000.*2\.1% away/)).toBeInTheDocument()
  expect(screen.getByText(/a sell is running now/)).toBeInTheDocument()
  expect(await screen.findByText('+$2.50')).toBeInTheDocument()
  expect(screen.getByText('1 of 1 won')).toBeInTheDocument()
  expect(screen.getByText('No closed trades yet')).toBeInTheDocument()
  expect(await screen.findByText(/No Fed, inflation or jobs news/)).toBeInTheDocument()
})

it('does not say that a rule waits for a price on the real account', async () => {
  show('LIVE')
  expect(await screen.findByText(/on the testnet only/)).toBeInTheDocument()
  expect(await screen.findByText('+$2.50')).toBeInTheDocument()
  expect(screen.queryByText(/sells below/)).not.toBeInTheDocument()
})

it('says when a rule is switched off', async () => {
  vi.spyOn(news, 'fetchNewsMove').mockResolvedValue({ ...NEWS, enabled: false })
  show('TESTNET')
  expect(await screen.findByText('Switched off.')).toBeInTheDocument()
})
