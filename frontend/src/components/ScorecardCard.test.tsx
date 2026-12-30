import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router'
import { afterEach, describe, expect, it, vi } from 'vitest'
import * as api from '../api/insightsApi'
import type { Scorecard } from '../api/insightsTypes'
import { dayOf, filterRange } from '../lib/dateFilter'
import { ScorecardCard } from './ScorecardCard'

const card: Scorecard = {
  since: '2026-12-04T12:00:00Z',
  lines: [
    {
      symbol: 'ALL',
      calls: 2,
      waitingOrLive: 0,
      missed: 0,
      wins: 1,
      losses: 1,
      winRatePct: 50,
      tp1Hits: 1,
      tp2Hits: 0,
      tp3Hits: 0,
      pointsWon: 10,
      pointsLost: -6,
      netPoints: 4,
    },
    {
      symbol: 'XAUTUSD',
      calls: 2,
      waitingOrLive: 0,
      missed: 0,
      wins: 1,
      losses: 1,
      winRatePct: 50,
      tp1Hits: 1,
      tp2Hits: 0,
      tp3Hits: 0,
      pointsWon: 10,
      pointsLost: -6,
      netPoints: 4,
    },
  ],
  predictions: [
    {
      decisionId: 7,
      symbol: 'XAUTUSD',
      madeAt: '2026-12-11T10:00:00Z',
      direction: 'LONG',
      setupType: 'BREAKOUT',
      conviction: 3,
      entry: 3700,
      stop: 3694,
      target1: 3710,
      target2: 3715,
      target3: 3720,
      targetPoints: 10,
      riskPoints: 6,
      result: 'WIN',
      bestTarget: 1,
      points: 10,
      bestMovePoints: 12,
      closedAt: '2026-12-11T11:00:00Z',
    },
  ],
}

describe('ScorecardCard', () => {
  afterEach(() => vi.restoreAllMocks())

  it('shows totals and each call with its outcome, and switches period', async () => {
    const spy = vi.spyOn(api, 'fetchScorecard').mockResolvedValue(card)
    render(
      <QueryClientProvider client={new QueryClient()}>
        <MemoryRouter>
          <ScorecardCard />
        </MemoryRouter>
      </QueryClientProvider>,
    )

    expect(
      await screen.findByText('All markets: 2 calls, 1 right, 1 wrong (50% right), +4 pts'),
    ).toBeInTheDocument()
    expect(screen.getByText('Stop 3,694 · TP 3,710 / 3,715 / 3,720')).toBeInTheDocument()
    expect(screen.getAllByText('50%').length).toBeGreaterThan(0)
    expect(screen.getAllByText('Won').some((el) => el.tagName === 'SPAN')).toBe(true)
    expect(spy).toHaveBeenCalledWith(filterRange({ preset: '7d' }, dayOf(Date.now())))

    await userEvent.click(screen.getByRole('button', { name: 'Today' }))
    expect(spy).toHaveBeenCalledWith(filterRange({ preset: 'today' }, dayOf(Date.now())))
  })

  it('says when the period was cut and lists the paper rules (R09)', async () => {
    vi.spyOn(api, 'fetchScorecard').mockResolvedValue({
      ...card,
      truncated: true,
      assumptionsVersion: 'paper-v2',
      assumptions: ['No trading fees or funding are taken off paper results.'],
    })
    render(
      <QueryClientProvider client={new QueryClient()}>
        <MemoryRouter>
          <ScorecardCard />
        </MemoryRouter>
      </QueryClientProvider>,
    )

    expect(await screen.findByRole('alert')).toHaveTextContent('the totals are only partial')
    expect(screen.getByText('How these paper results are measured')).toBeInTheDocument()
    expect(
      screen.getByText('No trading fees or funding are taken off paper results.'),
    ).toBeInTheDocument()
    expect(screen.getByText('Rules version paper-v2')).toBeInTheDocument()
  })

  it('shows no warning for a complete period', async () => {
    vi.spyOn(api, 'fetchScorecard').mockResolvedValue({ ...card, truncated: false })
    render(
      <QueryClientProvider client={new QueryClient()}>
        <MemoryRouter>
          <ScorecardCard />
        </MemoryRouter>
      </QueryClientProvider>,
    )

    await screen.findByText('All markets: 2 calls, 1 right, 1 wrong (50% right), +4 pts')
    expect(screen.queryByRole('alert')).toBeNull()
  })

  it('says how many repeated ideas count once', async () => {
    vi.spyOn(api, 'fetchScorecard').mockResolvedValue({ ...card, repeats: 5 })
    render(
      <QueryClientProvider client={new QueryClient()}>
        <MemoryRouter>
          <ScorecardCard />
        </MemoryRouter>
      </QueryClientProvider>,
    )
    expect(await screen.findByText(/^5 ideas were given twice/)).toBeInTheDocument()
  })
})
