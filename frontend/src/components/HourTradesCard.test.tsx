import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it, vi } from 'vitest'
import * as api from '../api/hourTradeApi'
import type { HourTrades } from '../api/hourTradeTypes'
import { HourTradesCard } from './HourTradesCard'

const VIEW: HourTrades = {
  enabled: true,
  parkedItself: false,
  closed: 0,
  won: 0,
  money: 0,
  resultR: 0,
  note: null,
  parkAtR: 3,
  reviewAfter: 30,
  countedFrom: '2027-01-04',
  rules: [
    {
      rule: 'GOLD_NIGHT_RETURN',
      symbol: 'XAUTUSD',
      ordersToo: true,
      next: '2027-01-06T22:55:00Z',
      trades: 2,
      won: 1,
      totalPct: 0.07,
      latest: [
        { at: '2027-01-05T22:55:00Z', movePct: 0.11, direction: 'SHORT', resultPct: 0.09 },
        { at: '2027-01-04T22:55:00Z', movePct: -0.01, direction: null, resultPct: null },
      ],
    },
    {
      rule: 'BITCOIN_OPEN_TURN',
      symbol: 'BTCUSD',
      ordersToo: false,
      next: '2027-01-06T14:30:00Z',
      trades: 0,
      won: 0,
      totalPct: 0,
      latest: [],
    },
  ],
}

/** Shows the card with the given answer from the backend. */
function show(view: HourTrades) {
  vi.spyOn(api, 'fetchHourTrades').mockResolvedValue(view)
  render(
    <QueryClientProvider
      client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}
    >
      <HourTradesCard />
    </QueryClientProvider>,
  )
}

describe('HourTradesCard (ADR-0209)', () => {
  afterEach(() => vi.restoreAllMocks())

  it('tells orders from practice and shows each rule’s results', async () => {
    show(VIEW)
    const [gold, bitcoin] = (await screen.findAllByText(/^Next:/)).map((e) => e.closest('li')!)
    expect(within(gold).getByText('testnet orders')).toBeInTheDocument()
    expect(within(gold).getByText(/Practice: 1 of 2 won/)).toHaveTextContent('+0.07% in total')
    expect(within(gold).getByText('no trade, too small')).toBeInTheDocument()
    expect(within(bitcoin).getByText('practice only')).toBeInTheDocument()
    expect(within(bitcoin).getByText('No practice trades yet.')).toBeInTheDocument()
  })

  it('says why it stopped and when to decide', async () => {
    const rules = [{ ...VIEW.rules[0], trades: 30 }]
    show({ ...VIEW, enabled: false, parkedItself: true, closed: 4, won: 1, money: -3.2, rules })
    expect(await screen.findByText(/after losing 3 times/)).toBeInTheDocument()
    expect(screen.getByText(/Testnet: 1 of 4 won/)).toBeInTheDocument()
    expect(screen.getByText(/Time to decide/)).toBeInTheDocument()
  })

  it('switches the gold orders off', async () => {
    const save = vi.spyOn(api, 'setHourTrades').mockResolvedValue({ ...VIEW, enabled: false })
    show(VIEW)
    await userEvent.click(await screen.findByRole('switch', { name: 'Place gold orders' }))
    expect(save.mock.calls[0][0]).toBe(false)
    expect(await screen.findByText(/only practises/)).toBeInTheDocument()
  })
})
