import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen } from '@testing-library/react'
import { afterEach, describe, expect, it, vi } from 'vitest'
import * as api from '../api/insightsApi'
import type { LevelCall, LevelCalls } from '../api/insightsTypes'
import { LevelCallsCard } from './LevelCallsCard'

const call = (over: Partial<LevelCall>): LevelCall => ({
  decisionId: 1,
  madeAt: '2026-12-22T05:00:00Z',
  level: '3640',
  side: 'RESISTANCE',
  expect: 'FAKE_BREAK',
  target: '3622',
  points: '18',
  reason: 'Buyers are tired and volume is low.',
  result: 'WAITING',
  settledAt: null,
  ...over,
})

const calls: LevelCalls = {
  symbol: 'XAUTUSD',
  days: 7,
  right: 5,
  decided: 9,
  open: [
    call({ decisionId: 3 }),
    call({ decisionId: 2, expect: 'BREAK', level: '3650', target: '3660', points: '10' }),
    call({
      decisionId: 3,
      side: 'SUPPORT',
      expect: 'TURN_BACK',
      level: '3622',
      target: '3634.5',
      points: '12.5',
      result: 'AT_LEVEL',
    }),
  ],
  past: [call({ decisionId: 1, result: 'WRONG', settledAt: '2026-12-22T04:00:00Z' })],
}

/** Renders the card with a fresh query cache. */
function renderCard() {
  render(
    <QueryClientProvider
      client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}
    >
      <LevelCallsCard symbol="XAUTUSD" tickSize="0.01" />
    </QueryClientProvider>,
  )
}

describe('LevelCallsCard', () => {
  afterEach(() => vi.restoreAllMocks())

  it('shows the newest call per side in plain words, with the record', async () => {
    vi.spyOn(api, 'fetchLevelCalls').mockResolvedValue(calls)
    renderCard()
    expect((await screen.findAllByText('Fake breakout, then down 18 points'))[0]).toBeVisible()
    expect(screen.getByText('Turns back, then up 12.5 points')).toBeInTheDocument()
    expect(screen.getByText(/Price got there, result still open/)).toBeInTheDocument()
    expect(screen.queryByText(/Breaks through/)).not.toBeInTheDocument()
    expect(
      screen.getByText('Last 7 days: 5 of 9 right. Guessing gets about half.'),
    ).toBeInTheDocument()
    expect(screen.getByText('Wrong')).toBeInTheDocument()
  })

  it('says when there is no call yet', async () => {
    vi.spyOn(api, 'fetchLevelCalls').mockResolvedValue({
      ...calls,
      right: 0,
      decided: 0,
      open: [],
      past: [],
    })
    renderCard()
    expect(await screen.findByText(/No open call/)).toBeInTheDocument()
    expect(screen.getByText(/No finished calls yet/)).toBeInTheDocument()
  })

  it('says when the calls cannot be loaded', async () => {
    vi.spyOn(api, 'fetchLevelCalls').mockRejectedValue(new Error('down'))
    renderCard()
    expect(await screen.findByRole('alert')).toHaveTextContent('Could not load the level calls.')
  })
})
