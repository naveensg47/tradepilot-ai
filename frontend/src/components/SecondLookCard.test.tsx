import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen } from '@testing-library/react'
import { afterEach, describe, expect, it, vi } from 'vitest'
import * as api from '../api/secondLookApi'
import type { SecondLooks } from '../api/secondLookTypes'
import { savedLine } from '../lib/secondLook'
import { SecondLookCard } from './SecondLookCard'

const VIEW: SecondLooks = {
  enabled: true,
  days: 30,
  markets: [
    {
      symbol: 'XAUTUSD',
      entered: { total: 6, won: 4, lost: 2, ranOut: 0, points: '11.5' },
      skipped: { total: 4, won: 1, lost: 2, ranOut: 0, points: '-14.2' },
      unanswered: 1,
      averageWaitSeconds: '4.1',
    },
  ],
  skipped: [
    {
      id: 2,
      symbol: 'XAUTUSD',
      direction: 'LONG',
      at: '2026-12-25T09:00:00Z',
      entry: '3600',
      reason: 'Gold closed below 3598, the level this buy leaned on.',
      outcome: 'STOP',
      points: '-9',
    },
    {
      id: 1,
      symbol: 'XAUTUSD',
      direction: 'SHORT',
      at: '2026-12-25T08:00:00Z',
      entry: '3620',
      reason: 'Buyers took the high at 3624.',
      outcome: null,
      points: null,
    },
  ],
}

/** Shows the card with the given answer from the backend. */
function show(view: SecondLooks) {
  vi.spyOn(api, 'fetchSecondLooks').mockResolvedValue(view)
  render(
    <QueryClientProvider
      client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}
    >
      <SecondLookCard />
    </QueryClientProvider>,
  )
}

describe('SecondLookCard (ADR-0134)', () => {
  afterEach(() => vi.restoreAllMocks())

  it('compares skipped with entered trades and says it is early', async () => {
    show(VIEW)
    expect(
      await screen.findByText('Skipping saved 14.2 points so far (too few to judge)'),
    ).toBeInTheDocument()
    expect(screen.getByText('4 won, 2 lost')).toBeInTheDocument()
    expect(screen.getByText('1 won, 2 lost, 1 still open')).toBeInTheDocument()
    expect(screen.getByText(/1 entered as planned because no answer/)).toBeInTheDocument()
    expect(screen.getByText('Would have lost 9 points')).toBeInTheDocument()
    expect(screen.getByText('Still being followed')).toBeInTheDocument()
  })

  it('explains itself before the first check and when switched off', async () => {
    show({ ...VIEW, markets: [], skipped: [] })
    expect(await screen.findByText(/Nothing checked yet/)).toBeInTheDocument()
  })

  it('says when skipping missed profit', () => {
    const market = {
      ...VIEW.markets[0],
      skipped: { total: 12, won: 8, lost: 4, ranOut: 0, points: '30' },
    }
    expect(savedLine(market)).toEqual({ text: 'Skipping missed 30 points', good: false })
    expect(savedLine({ ...market, skipped: { ...market.skipped, won: 0, lost: 0 } })).toBeNull()
  })
})
