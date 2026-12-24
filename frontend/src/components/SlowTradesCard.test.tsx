import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it, vi } from 'vitest'
import * as api from '../api/slowTradesApi'
import type { SlowTrade, SlowTrades } from '../api/slowTradesTypes'
import { SlowTradesCard } from './SlowTradesCard'

const OPEN: SlowTrade = {
  id: 2,
  symbol: 'XAUTUSD',
  direction: 'SHORT',
  status: 'OPEN',
  openedAt: '2026-12-22T10:00:00Z',
  entry: 3579,
  stop: 3779,
  target: 3479,
  closedAt: null,
  exitPrice: null,
  resultPoints: null,
  resultR: null,
  lastPrice: 3560,
  checkedAt: new Date().toISOString(),
}
const LOST: SlowTrade = {
  ...OPEN,
  id: 1,
  symbol: 'BTCUSD',
  direction: 'LONG',
  status: 'STOPPED',
  entry: 45000,
  stop: 38000,
  target: 48500,
  closedAt: '2026-12-20T10:00:00Z',
  exitPrice: 38000,
  resultPoints: -7100,
  resultR: -1.01,
  lastPrice: null,
  checkedAt: null,
}

/** Shows the card with the given answer from the backend. */
function show(view: SlowTrades) {
  vi.spyOn(api, 'fetchSlowTrades').mockResolvedValue(view)
  render(
    <QueryClientProvider
      client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}
    >
      <SlowTradesCard />
    </QueryClientProvider>,
  )
}

describe('SlowTradesCard (ADR-0130)', () => {
  afterEach(() => vi.restoreAllMocks())

  it('shows the open trade, the finished one and the record, and says no orders are sent', async () => {
    show({ enabled: true, closed: 1, won: 0, totalR: -1.01, trades: [OPEN, LOST] })
    expect(await screen.findByText('+19 pts')).toBeInTheDocument()
    expect(screen.getByText('−7,100 pts')).toBeInTheDocument()
    expect(screen.getByText(/0 of 1 finished trades won.*−1\.01 times/)).toBeInTheDocument()
    expect(screen.getByText(/Open, price checked/)).toBeInTheDocument()
    expect(screen.getByText(/Stopped out/)).toBeInTheDocument()
    expect(screen.getByText('no orders sent')).toBeInTheDocument()
  })

  it('switches off and says the open trade goes on', async () => {
    const on = { enabled: true, closed: 0, won: 0, totalR: 0, trades: [OPEN] }
    const save = vi.spyOn(api, 'setSlowTrades').mockResolvedValue({ ...on, enabled: false })
    show(on)
    await userEvent.click(await screen.findByRole('switch', { name: 'Start new ones' }))
    expect(save.mock.calls[0][0]).toBe(false)
    expect(await screen.findByText(/still followed to its end/)).toBeInTheDocument()
    expect(screen.getByRole('switch')).not.toBeChecked()
  })

  it('keeps the old state and says so when saving fails', async () => {
    vi.spyOn(api, 'setSlowTrades').mockRejectedValue(new Error('down'))
    show({ enabled: true, closed: 0, won: 0, totalR: 0, trades: [] })
    expect(await screen.findByText(/No trade yet/)).toBeInTheDocument()
    await userEvent.click(screen.getByRole('switch'))
    expect(await screen.findByRole('alert')).toHaveTextContent('Could not save')
    expect(screen.getByRole('switch')).toBeChecked()
  })
})
