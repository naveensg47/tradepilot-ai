import { describe, it, vi, expect } from 'vitest'
import { render, screen, fireEvent } from '@testing-library/react'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { MemoryRouter } from 'react-router'
import { DecisionAudit } from './DecisionAudit'
import { getAuthJson } from '../api/http'
import {
  coverage,
  performance,
  comparison,
  type Fill,
  type Trial,
  type Audit,
} from '../lib/decisionAudit'
vi.mock('../hooks/useAccountChoice', () => ({
  useAccountChoice: () => ({ account: 'TESTNET', ready: true, setAccount: vi.fn() }),
}))
vi.mock('../api/http', () => ({ getAuthJson: vi.fn() }))
vi.mock('../hooks/useAutopilotStatus', () => ({ useAutopilotStatus: () => ({ isError: true }) }))
const fill: Fill = {
  id: 1,
  opened: 300,
  closed: 600,
  net: -3,
  fees: 1,
  venue: 'TESTNET',
  regime: 'RANGING',
  style: 'SCALP',
  setup: 'SWEEP',
  side: 'SHORT',
  reason: 'STOPPED',
  delay: 12,
  entryDrift: 1.24,
  afterExit: -14.56,
  move: -4,
  favorable: null,
  adverse: null,
}
const trial: Trial = {
  watch: {
    decisionId: 32,
    source: 900,
    gate: 'NO_SETUP',
    regime: 'RANGING',
    prior: 1,
    target: 10,
    atr: 4,
    friction: 1,
  },
  bars: [{ time: 900, open: 123, high: 125, low: 121, close: 122 }],
  state: 'SCORED',
  side: -1,
  level: 123,
  entry: 1500,
  trigger: 1200,
  price: 122,
  stop: 124,
  net: 3,
  stressed: 2,
}
const data: Audit = {
  symbol: 'BTCUSD',
  asOf: 1500,
  nextClose: 1800,
  eligible: 2,
  exposed: 0,
  unavailable: 0,
  fills: [fill],
  trials: [
    trial,
    { ...trial, watch: { ...trial.watch, decisionId: 41, gate: 'PLAN_ORDER_FLOW_AGAINST' } },
  ],
  slots: ['NO_READ', 'NO_READ', 'RECORDED', 'NO_BAR', 'PENDING'].map((state, i) => ({
    time: (i + 1) * 300,
    state,
    gate: null,
    ai: null,
    id: null,
    decided: null,
  })),
}
function desk() {
  render(
    <MemoryRouter>
      <QueryClientProvider client={new QueryClient()}>
        <DecisionAudit />
      </QueryClientProvider>
    </MemoryRouter>,
  )
  fireEvent.click(screen.getByRole('button', { name: /Decision audit/ }))
}
describe('Decision audit', () => {
  it('groups gaps by cause and excludes the pending slot', () => {
    expect(coverage([...data.slots, { ...data.slots[0]!, state: 'NOT_SCHEDULED' }])).toMatchObject({
      due: 4,
      good: 1,
      gaps: [
        { count: 2, state: 'NO_READ' },
        { count: 1, state: 'NO_BAR' },
      ],
    })
  })
  it('orders drawdown from zero, preserves after-fee P&L and splits venues', () => {
    const trades = [
      { ...fill, id: 2, closed: 700, net: 4 },
      { ...fill, id: 3, venue: 'LIVE' },
      fill,
    ]
    expect(performance(trades, false)).toMatchObject([
      { n: 1, dd: 3 },
      { n: 2, net: 1, fees: 2, dd: 3, expectancy: 0.5 },
    ])
    expect(performance([fill, { ...fill, regime: 'UP' }], true)).toHaveLength(2)
  })
  it('keeps unscored and pending paths out of the comparison', () => {
    expect(comparison([])).toMatchObject({ n: 0, net: null })
    expect(comparison([trial, { ...trial, state: 'GAP' }, { ...trial, net: null }])).toMatchObject({
      n: 1,
      net: 3,
      stress: 2,
    })
  })
  it('links simultaneous plan and direct reads separately and opens the execution view', async () => {
    vi.mocked(getAuthJson).mockResolvedValueOnce(['BTCUSD']).mockResolvedValue(data)
    desk()
    expect(await screen.findByRole('link', { name: 'Read #32' })).toHaveAttribute(
      'href',
      '/insights/32',
    )
    expect(screen.getByText('Account status unknown')).toBeVisible()
    fireEvent.click(screen.getByText('Blocked triggers'))
    expect(screen.getByText('Read #41')).toBeVisible()
    fireEvent.click(screen.getByText('Decision timeline'))
    expect(screen.getByText(/3 missing or late/)).toBeVisible()
    fireEvent.click(screen.getByText('Trade outcomes'))
    expect(screen.getByText('testnet · sweep')).toBeVisible()
    expect(getAuthJson).toHaveBeenCalledWith(expect.stringContaining('venue=TESTNET'))
    expect(screen.getByText('1.24')).toBeVisible()
    expect(screen.getByText('-14.56')).toBeVisible()
  })
  it('explains a rejected target and offers manual refresh for a week', async () => {
    vi.mocked(getAuthJson)
      .mockResolvedValueOnce(['BTCUSD'])
      .mockResolvedValue({
        ...data,
        trials: [
          {
            ...trial,
            state: 'COST_OR_LATE',
            watch: { ...trial.watch, target: 200 },
            net: null,
            stressed: null,
          },
        ],
      })
    desk()
    expect(await screen.findByText(/200-point target/)).toBeVisible()
    expect(screen.queryByText('Gold')).toBeNull()
    fireEvent.change(screen.getByLabelText('Audit window'), { target: { value: '7' } })
    expect(await screen.findByText('Refresh seven days')).toBeVisible()
  })
  it('shows a failed request instead of stale readiness', async () => {
    vi.mocked(getAuthJson).mockRejectedValueOnce(new Error('offline'))
    desk()
    expect(await screen.findByRole('alert')).toHaveTextContent('unavailable')
  })
})
