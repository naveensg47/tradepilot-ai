import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import type { ReactElement } from 'react'
import { MemoryRouter } from 'react-router'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import * as api from '../api/workshopApi'
import type {
  AccountStrategies,
  LeagueRow,
  StrategyCard,
  StrategyFinding,
  StrategyLeague,
} from '../api/workshopTypes'
import { ZERODHA_STRATEGY_TABS } from '../lib/areas'
import { ZERODHA } from '../lib/brokers'
import { AccountStrategiesPage } from './AccountStrategiesPage'
import { LeaguePage } from './LeaguePage'

// The chart library draws on a canvas, which the test browser does not have.
vi.mock('../components/RCurveChart', () => ({ RCurveChart: () => <div /> }))
vi.mock('../api/workshopApi')

/** A strategy in words. */
function card(id: string, name: string): StrategyCard {
  return {
    id,
    market: 'NIFTY50',
    type: 'INTRADAY',
    name,
    kind: 'Breakout',
    candle: '5m',
    entry: 'Enters on a break.',
    exit: 'Closes at 15:10.',
  }
}

const SLICE = { trades: 18, won: 15, average: 0.079, total: 1.4, worstDip: 0.3 }

/** A found strategy with a verdict. */
function finding(id: string, name: string, verdict: StrategyFinding['verdict']): StrategyFinding {
  return {
    card: card(id, name),
    verdict,
    from: '2026-10-09T00:00:00Z',
    split: '2026-12-07T00:00:00Z',
    to: '2027-01-01T00:00:00Z',
    older: SLICE,
    unseen: SLICE,
    luckPct: 98,
    checks: [{ code: 'BEATS_LUCK', passed: false, detail: 'Luck does this 98% of the time.' }],
    curve: [],
  }
}

const STRATEGIES: AccountStrategies = {
  markets: [{ key: 'NIFTY50', name: 'Nifty 50' }],
  slots: [
    {
      market: 'NIFTY50',
      type: 'INTRADAY',
      builtIn: { card: card('own', 'Sell the other side'), pastTest: 'Not proven.', since: null },
      picked: null,
    },
  ],
  search: null,
  found: {
    at: '2027-01-01T19:00:00Z',
    report: {
      tried: 5616,
      from: '2026-10-09T00:00:00Z',
      to: '2027-01-01T00:00:00Z',
      findings: [
        finding('cobra', 'Polished Cobra', 'PROMISING'),
        finding('owl', 'Tired Owl', 'FAILED'),
      ],
    },
  },
}

/** A league member. */
function member(id: number, name: string, over: Partial<LeagueRow>): LeagueRow {
  return {
    id,
    card: card(name, name),
    level: 'STARTING',
    trading: false,
    joinedAt: '2027-01-01T00:00:00Z',
    leftAt: null,
    result: SLICE,
    money: 214_220,
    luckPct: null,
    curve: [],
    ...over,
  }
}

const LEAGUE: StrategyLeague = {
  markets: STRATEGIES.markets,
  stake: { currency: 'INR', start: 200_000, perTrade: 10_000 },
  enoughTrades: 30,
  maxLuckPct: 5,
  picks: true,
  rows: [
    member(1, 'Polished Cobra', {}),
    member(2, 'Sell the other side', { trading: true, level: 'BEHIND', money: 190_000 }),
  ],
}

/** Shows a page at an address with its data loaded from the mocked API. */
function show(page: ReactElement, at = '/') {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  render(
    <QueryClientProvider client={client}>
      <MemoryRouter initialEntries={[at]}>{page}</MemoryRouter>
    </QueryClientProvider>,
  )
}

beforeEach(() => {
  vi.resetAllMocks()
  vi.mocked(api.fetchAccountStrategies).mockResolvedValue(STRATEGIES)
  vi.mocked(api.fetchLeague).mockResolvedValue({ ...LEAGUE, rows: [] })
})

describe('the strategies page of an account', () => {
  const page = <AccountStrategiesPage broker={ZERODHA} tabs={ZERODHA_STRATEGY_TABS} />

  it('says plainly that nothing passed, and starts a search', async () => {
    show(page, '/?tab=intraday')
    expect(await screen.findByText('No strategy passed every check.')).toBeVisible()
    fireEvent.click(screen.getByRole('button', { name: 'Find strategies' }))
    await waitFor(() => expect(api.startStrategySearch).toHaveBeenCalledWith('zerodha'))
  })

  it('uses a strategy only after its weak points were shown', async () => {
    show(page, '/?tab=intraday')
    const row = within(await screen.findByRole('listitem', { name: 'Polished Cobra' }))
    fireEvent.click(row.getByText('Polished Cobra'))
    fireEvent.click(row.getByRole('button', { name: 'Review and use' }))
    expect(row.getByText('Not passed: better than luck.')).toBeInTheDocument()
    expect(api.pickStrategy).not.toHaveBeenCalled()
    fireEvent.click(row.getByRole('button', { name: 'Adopt now' }))
    await waitFor(() => expect(api.pickStrategy).toHaveBeenCalledWith('zerodha', 'cobra'))
  })

  it('does not offer a strategy that lost on newer prices', async () => {
    show(page, '/?tab=intraday')
    await screen.findByText(/1 looked good at first/)
    const row = within(screen.getByRole('listitem', { name: 'Tired Owl', hidden: true }))
    expect(row.getByRole('button', { name: 'Review and use', hidden: true })).toBeDisabled()
  })

  it('goes back to the own rule', async () => {
    const [slot] = STRATEGIES.slots
    const picked = {
      card: card('cobra', 'Polished Cobra'),
      pastTest: 'Not proven.',
      since: '2027-01-01T00:00:00Z',
    }
    vi.mocked(api.fetchAccountStrategies).mockResolvedValue({
      ...STRATEGIES,
      slots: [{ ...slot, picked }],
    })
    show(page, '/?tab=intraday')
    fireEvent.click(await screen.findByRole('button', { name: 'Go back to Sell the other side' }))
    await waitFor(() =>
      expect(api.stopStrategy).toHaveBeenCalledWith('zerodha', 'NIFTY50', 'INTRADAY'),
    )
  })
})

describe('the league page', () => {
  const page = <LeaguePage broker={ZERODHA} tabs={ZERODHA_STRATEGY_TABS} />

  it('groups members by level, and a strategy in use cannot be taken out', async () => {
    vi.mocked(api.fetchLeague).mockResolvedValue(LEAGUE)
    show(page)
    const early = await screen.findByRole('region', { name: 'Too early to say' })
    expect(within(early).getByText('₹2,14,220')).toBeVisible()
    const behind = screen.getByRole('region', { name: 'No profit after enough trades' })
    expect(within(behind).queryByText('Take out')).not.toBeInTheDocument()
    fireEvent.click(within(early).getByText('Take out'))
    await waitFor(() => expect(api.leaveLeague).toHaveBeenCalledWith('zerodha', 1))
  })

  it('offers no picking where the account picks elsewhere', async () => {
    vi.mocked(api.fetchLeague).mockResolvedValue({ ...LEAGUE, picks: false })
    show(page)
    await screen.findByRole('region', { name: 'Too early to say' })
    expect(screen.queryByText('Review and use')).not.toBeInTheDocument()
  })
})
