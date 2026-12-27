import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { startStrategyNow } from '../api/researchApi'
import type { AdoptedStrategy, StrategyLive, StrategyTrial } from '../api/researchTypes'
import { groupInUse, type InUseItem } from '../lib/research'
import { StrategyInUse } from './StrategyInUse'

vi.mock('../api/researchApi', () => ({
  retireStrategy: vi.fn(),
  startStrategyNow: vi.fn(() => Promise.resolve()),
}))

const STRATEGY: AdoptedStrategy = {
  id: 7,
  name: 'Copper Bison',
  symbol: 'XAUTUSD',
  style: 'SWING',
  family: 'BREAKOUT',
  timeframe: '1h',
  params: { lookback: 55, trend: 200 },
  stopPoints: 35,
  targetPoints: 40,
  breakEvenAtR: 0,
  timeStopBars: 60,
  candidateId: 'c7',
  adoptedAt: '2026-12-27T07:00:00Z',
  regime: null,
  withTrendOnly: false,
  playbookId: null,
}

const TRIAL: StrategyTrial = {
  day: 2,
  days: 3,
  endsAt: '2099-12-30T07:00:00Z',
  practice: { open: 0, closed: 1, wins: 0, totalR: -1.05 },
  extended: false,
}

/** Shows the strategy, on trial or not. */
function show(trial: StrategyTrial | null) {
  const live: StrategyLive = {
    adoptedStrategyId: 7,
    symbol: 'XAUTUSD',
    style: 'SWING',
    checkedAt: null,
    note: null,
    venue: 'TESTNET',
    open: 0,
    closed: 0,
    wins: 0,
    pnl: 0,
    trial,
  }
  render(
    <QueryClientProvider client={new QueryClient()}>
      <StrategyInUse
        item={groupInUse([STRATEGY])[0] as InUseItem}
        tested={null}
        candidates={[]}
        window={undefined}
        riskPct={1}
        health={null}
        live={[live]}
      />
    </QueryClientProvider>,
  )
}

describe('StrategyInUse', () => {
  beforeEach(() => vi.clearAllMocks())

  it('shows the day of the trial and its practice trades, and starts early on request', async () => {
    show(TRIAL)
    expect(screen.getByText('On trial, day 2 of 3')).toBeVisible()
    expect(screen.getByText(/^Practice: 0 of 1 trade won, -1\.\d+R after costs\.$/)).toBeVisible()
    expect(screen.getByText(/not that the strategy is good/)).toBeVisible()
    expect(screen.queryByText(/trades: /)).not.toBeInTheDocument()

    await userEvent.click(screen.getByRole('button', { name: 'Start trading now' }))
    expect(vi.mocked(startStrategyNow).mock.calls[0]?.[0]).toBe(7)
  })

  it('says why a trial takes longer', () => {
    show({ ...TRIAL, day: 3, extended: true })
    expect(screen.getByText('On trial, longer than planned')).toBeVisible()
    expect(screen.getByText(/Practice lost too much/)).toBeVisible()
  })

  it('shows real trades once it is not on trial', () => {
    show(null)
    expect(screen.getByText('In use')).toBeVisible()
    expect(screen.getByText('Testnet trades: none yet.')).toBeVisible()
    expect(screen.queryByRole('button', { name: 'Start trading now' })).not.toBeInTheDocument()
  })
})
