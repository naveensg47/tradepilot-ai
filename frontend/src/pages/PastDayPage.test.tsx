import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import { MemoryRouter } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import * as api from '../api/pastDayApi'
import type {
  PastDay,
  PastDayAi,
  PastDayChains,
  PastDayMarket,
  PastDayTrade,
} from '../api/pastDayTypes'
import { PastDayPage } from './PastDayPage'

// The chart library draws on a canvas, which the test browser does not have.
vi.mock('../components/CandleChart', () => ({
  CandleChart: ({ bars }: { bars: unknown[] }) => <div data-testid="chart">{bars.length}</div>,
}))

const NIFTY: PastDayMarket = {
  key: 'NIFTY50',
  name: 'Nifty 50',
  account: 'ZERODHA',
  days: ['2026-12-31', '2026-12-30'],
}
const BTC: PastDayMarket = { ...NIFTY, key: 'BTCUSD', name: 'Bitcoin', account: 'DELTA' }
const TODAY = '2027-01-05'
const OPENS = Date.parse('2026-12-31T03:45:00Z')
const iso = (minute: number) => new Date(OPENS + minute * 60_000).toISOString()

const TRADE: PastDayTrade = {
  type: 'SCALP',
  strategy: 'Push with the day',
  side: 'SELL',
  reason: 'A push down.',
  openedAt: iso(60),
  entry: 25_096,
  stop: 25_175,
  target: 24_940,
  closedAt: iso(90),
  exit: 25_180,
  ended: 'STOP',
  money: -1830,
  risk: 9000,
  options: {
    units: 65,
    legs: [
      {
        side: 'BUY',
        kind: 'PE',
        strike: 25_000,
        expiry: '2027-01-05',
        entry: 100,
        last: 72,
        prices: [100, 120, 72],
      },
    ],
    minutes: [60, 70, 90],
    money: [-60, 1240, -1830],
  },
}

const DAY: PastDay = {
  market: NIFTY,
  chart: {
    zone: 'Asia/Kolkata',
    currency: 'INR',
    opens: iso(0),
    closes: iso(375),
    candles: Array.from({ length: 75 }, (_, i) => ({
      start: iso(i * 5),
      open: 25_000,
      high: 25_010,
      low: 24_990,
      close: 25_000,
    })),
  },
  rules: { trades: [TRADE], missed: [], notes: ['Option prices are estimated.'] },
}

const AI: PastDayAi = {
  unavailable: null,
  model: 'm',
  choices: [
    { everyMinutes: 60, questions: 6, expectedUsd: 0.11, mostUsd: 0.6 },
    { everyMinutes: 15, questions: 23, expectedUsd: 0.42, mostUsd: 2.3 },
  ],
  freeTodayUsd: 1,
  run: null,
  reads: [],
  result: null,
}

const CHAINS: PastDayChains = {
  lot: 65,
  estimated: true,
  chains: [
    {
      expiry: '2027-01-05',
      strikes: [24_950, 25_000, 25_050],
      before: { at: iso(-1000), spot: 25_000, calls: [150, 120, 90], puts: [70, 90, 110] },
      steps: [5, 70, 375].map((m, i) => ({
        at: iso(m),
        spot: 25_000,
        calls: [150 + i, 120 + i, 90 + i],
        puts: [70, 90 + 9 * i, 110],
      })),
    },
  ],
}

function show(account: 'DELTA' | 'ZERODHA' = 'ZERODHA', at = '/') {
  render(
    <QueryClientProvider client={new QueryClient()}>
      <MemoryRouter initialEntries={[at]}>
        <PastDayPage account={account} />
      </MemoryRouter>
    </QueryClientProvider>,
  )
}

describe('PastDayPage', () => {
  beforeEach(() => {
    vi.spyOn(api, 'fetchPastDayMarkets').mockResolvedValue([BTC, NIFTY])
    vi.spyOn(api, 'fetchPastDay').mockResolvedValue(DAY)
    vi.spyOn(api, 'fetchPastDayAi').mockResolvedValue(AI)
    vi.spyOn(api, 'fetchPastDayOptions').mockResolvedValue(CHAINS)
    vi.spyOn(api, 'fetchPractice').mockResolvedValue({
      today: TODAY,
      streak: 0,
      best: 0,
      rounds: [],
    })
  })
  afterEach(() => vi.restoreAllMocks())

  it('starts without giving the day away and shows all when asked', async () => {
    show()
    expect(await screen.findByTestId('chart')).toHaveTextContent('6')
    expect(screen.getByText('No open trade right now.')).toBeInTheDocument()
    expect(screen.queryByText('−₹1,830')).not.toBeInTheDocument()

    fireEvent.click(screen.getByRole('button', { name: 'Next event' }))
    const open = screen.getByRole('region', { name: 'Open trades' })
    expect(open).toHaveTextContent('Bought 25,000 PE5 Jan65 units at ₹100.00')
    expect(open).toHaveTextContent('−₹60')
    expect(open).not.toHaveTextContent('72.00')
    // The option it holds is marked in the chain.
    const chain = await screen.findByRole('region', { name: 'Option chain' })
    expect(within(chain).getByRole('button', { name: '25,000 PE, bought' })).toHaveTextContent(
      '90.0',
    )
    expect(chain).toHaveTextContent('Estimated')

    fireEvent.change(screen.getByRole('slider'), { target: { value: String(OPENS / 1000 + 4260) } })
    expect(open).toHaveTextContent('₹120.00 +20.00%')
    expect(screen.getByRole('region', { name: 'Strategies so far' })).toHaveTextContent('+₹1,240')
    expect(within(chain).getByRole('button', { name: '25,000 PE, bought' })).toHaveTextContent(
      '99.0+10%',
    )

    fireEvent.click(screen.getByRole('button', { name: 'Show the result' }))
    expect(screen.getByTestId('chart')).toHaveTextContent('75')
    const closed = screen.getByRole('region', { name: 'Closed trades' })
    expect(within(closed).getByText('Stopped out')).toBeInTheDocument()
    expect(closed).toHaveTextContent('₹72.00 −28.00%')
    expect(screen.getByRole('region', { name: 'Strategies so far' })).toHaveTextContent('−₹1,830')
  })

  it('replays the hardest days and opens one in the player', async () => {
    vi.spyOn(api, 'fetchHardDays').mockResolvedValue({
      days: [
        { day: '2020-03-23', movePct: -12.7, rangePct: 13.3, story: 'Lockdowns were announced.' },
      ],
      stakes: null,
    })
    show()
    fireEvent.click(await screen.findByRole('button', { name: 'Hardest days' }))
    const worst = await screen.findByRole('region', { name: 'Worst result' })
    await waitFor(() => expect(worst).toHaveTextContent('−₹1,830 on Nifty 50, Mon 23 Mar 2020'))

    fireEvent.click(screen.getByRole('button', { name: 'Watch it' }))
    expect(await screen.findByTestId('chart')).toBeInTheDocument()
    expect(screen.getByRole('combobox', { name: 'Day' })).toHaveValue('2020-03-23')
  })

  it('offers only the account’s own markets', async () => {
    show('DELTA')
    expect(await screen.findByRole('button', { name: 'Bitcoin' })).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Nifty 50' })).not.toBeInTheDocument()
  })

  it('asks the AI only after the tap on the price', async () => {
    const start = vi.spyOn(api, 'startPastDayAi').mockResolvedValue({
      ...AI,
      choices: [],
      run: {
        status: 'ASKED',
        everyMinutes: 15,
        questions: 23,
        expectedUsd: 0.42,
        costUsd: null,
        sentAt: iso(0),
        note: null,
      },
    })
    show()
    expect(await screen.findByRole('button', { name: 'Start for about $0.11' })).toBeEnabled()
    fireEvent.click(screen.getByRole('button', { name: 'Every 15 minutes' }))
    expect(screen.getByText(/waits until there is room/)).toBeInTheDocument()
    expect(start).not.toHaveBeenCalled()
    fireEvent.click(screen.getByRole('button', { name: 'Start for about $0.42' }))
    await waitFor(() => expect(start).toHaveBeenCalledWith('NIFTY50', '2026-12-31', 15))
    expect(await screen.findByText(/working through the day/)).toBeInTheDocument()
  })

  it('draws the AI’s trades once it has traded', async () => {
    vi.spyOn(api, 'fetchPastDayAi').mockResolvedValue({
      ...AI,
      run: {
        status: 'DONE',
        everyMinutes: 60,
        questions: 6,
        expectedUsd: 0.11,
        costUsd: 0.09,
        sentAt: iso(0),
        note: null,
      },
      reads: [{ at: iso(75), action: 'NONE', words: 'No clear side.', waiting: [] }],
      result: {
        trades: [{ ...TRADE, strategy: 'The AI’s own plan', money: 700, ended: 'TARGET' }],
        missed: [],
        notes: [],
      },
    })
    show()
    fireEvent.click(await screen.findByRole('button', { name: 'Show the result' }))
    expect(await screen.findByRole('region', { name: 'The AI so far' })).toHaveTextContent('+₹700')
    fireEvent.click(screen.getByRole('button', { name: 'What happened' }))
    expect(screen.getByText('The AI stays out')).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Every hour' })).not.toBeInTheDocument()
  })

  it('lets the user trade a hidden day and shows the others only at the end', async () => {
    vi.spyOn(api, 'fetchHiddenDay').mockResolvedValue({ day: '2026-12-30' })
    vi.spyOn(api, 'fetchGames').mockResolvedValue([])
    const mine: PastDayTrade = {
      ...TRADE,
      side: 'BUY',
      strategy: 'Your own trade',
      openedAt: iso(31),
      closedAt: iso(50),
      ended: 'TARGET',
      money: 900,
    }
    const play = vi
      .spyOn(api, 'playOrders')
      .mockResolvedValue({ trades: [mine], missed: [], notes: [] })
    const score = { money: 900, trades: 1, won: 1 }
    const finish = vi.spyOn(api, 'finishGame').mockResolvedValue([
      {
        market: 'NIFTY50',
        day: '2026-12-30',
        currency: 'INR',
        own: score,
        rules: { ...score, money: -1830 },
        ai: null,
      },
    ])
    show()
    fireEvent.click(await screen.findByRole('button', { name: 'You against the AI' }))
    fireEvent.click(await screen.findByRole('button', { name: 'Buy' }))

    await waitFor(() => expect(play).toHaveBeenCalledOnce())
    expect(play.mock.calls[0]?.[2]).toMatchObject([
      { at: iso(30), side: 'BUY', type: 'SCALP', closeAt: null },
    ])
    expect(await screen.findByText('Your order is going in.')).toBeInTheDocument()
    expect(screen.queryByText(/30 Dec/)).not.toBeInTheDocument()
    expect(screen.queryByRole('region', { name: 'Strategies so far' })).not.toBeInTheDocument()

    fireEvent.click(screen.getByRole('button', { name: '+5 minutes' }))
    expect(screen.getByRole('button', { name: 'Close now' })).toBeInTheDocument()
    expect(screen.queryByText('+₹900')).not.toBeInTheDocument()

    fireEvent.click(screen.getByRole('button', { name: 'End the day' }))
    const result = screen.getByRole('region', { name: 'Result' })
    expect(result).toHaveTextContent('You did best')
    expect(result).toHaveTextContent('Wed 30 Dec')
    await waitFor(() => expect(finish).toHaveBeenCalledOnce())
    expect(await screen.findByRole('region', { name: 'Your record' })).toHaveTextContent(
      'on 1 of 1 day',
    )
  })

  it('plays today’s practice round and shows its stars at the end', async () => {
    const round = { on: TODAY, market: 'NIFTY50', day: '2026-12-30' }
    vi.spyOn(api, 'fetchGames').mockResolvedValue([])
    vi.spyOn(api, 'startPractice').mockResolvedValue({
      ...round,
      stars: null,
      money: null,
      currency: null,
    })
    vi.spyOn(api, 'finishGame').mockImplementation(() => {
      vi.mocked(api.fetchPractice).mockResolvedValue({
        today: TODAY,
        streak: 3,
        best: 3,
        rounds: [{ ...round, stars: 2, money: 900, currency: 'INR' }],
      })
      return Promise.resolve([])
    })
    show('ZERODHA', '/?practice')
    expect(await screen.findByRole('button', { name: 'Buy' })).toBeInTheDocument()
    expect(screen.queryByText(/30 Dec/)).not.toBeInTheDocument()
    expect(screen.queryByRole('group', { name: 'Market' })).not.toBeInTheDocument()

    fireEvent.click(screen.getByRole('button', { name: 'End the day' }))
    expect(await screen.findByRole('img', { name: '2 of 3 stars' })).toBeInTheDocument()
    expect(screen.getByText(/3 days in a row/)).toBeInTheDocument()
    expect(screen.getByRole('region', { name: 'Result' })).toBeInTheDocument()
  })

  it('shows the server’s reason when a day cannot be loaded', async () => {
    vi.spyOn(api, 'fetchPastDay').mockRejectedValue(new Error('x'))
    show()
    expect(await screen.findByRole('alert')).toHaveTextContent('could not be loaded')
  })
})
