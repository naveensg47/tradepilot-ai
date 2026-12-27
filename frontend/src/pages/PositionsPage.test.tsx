import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { fireEvent, render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import * as api from '../api/autopilotApi'
import type { Trade } from '../api/autopilotTypes'
import * as venueApi from '../api/venueApi'
import { dayOf, filterRange } from '../lib/dateFilter'
import { PositionsPage } from './PositionsPage'

/** A finished trade; only what the list needs. */
const CLOSED = {
  id: 1,
  decisionId: 1,
  symbol: 'BTCUSD',
  direction: 'LONG',
  status: 'CLOSED',
  plannedEntry: '100',
  entryPrice: '100',
  exitPrice: '101',
  pnl: '5',
  fees: '0.1',
  exitReason: 'TAKE_PROFIT',
  createdAt: '2026-12-20T10:00:00Z',
  closedAt: '2026-12-20T11:00:00Z',
} as unknown as Trade

/** Opens the Trades page at an address. */
function open(address = '/positions') {
  render(
    <QueryClientProvider
      client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}
    >
      <MemoryRouter initialEntries={[address]}>
        <PositionsPage />
      </MemoryRouter>
    </QueryClientProvider>,
  )
}

describe('PositionsPage date filter (ADR-0117)', () => {
  beforeEach(() => {
    vi.spyOn(api, 'fetchExchangeAccount').mockReturnValue(new Promise(() => {}))
    vi.spyOn(venueApi, 'fetchVenue').mockResolvedValue({
      venue: 'TESTNET',
      testnet: true,
      testnetKey: true,
      liveKey: false,
      liveAllowed: true,
      openTrades: 0,
      blocker: null,
      balance: null,
    })
  })
  /** ADR-0153: the account in use first, and the other one on request. */
  it('shows one Delta account at a time', async () => {
    const spy = vi.spyOn(api, 'fetchTrades').mockResolvedValue([])
    open()
    expect(await screen.findByText(/No testnet trades yet/)).toBeInTheDocument()

    await userEvent.click(screen.getByRole('button', { name: 'Real money' }))

    expect(await screen.findByText(/No real money trades yet/)).toBeInTheDocument()
    expect(spy).toHaveBeenLastCalledWith(50, {}, 'LIVE')
  })

  it('shows no totals while the account cannot be read, so the two are never added up', async () => {
    vi.spyOn(venueApi, 'fetchVenue').mockRejectedValue(new Error('down'))
    const spy = vi.spyOn(api, 'fetchTrades').mockResolvedValue([CLOSED])
    open()
    expect(await screen.findByText('Finished')).toBeInTheDocument()
    expect(spy).toHaveBeenLastCalledWith(50, {}, undefined)
    expect(screen.queryByText('Won / lost')).toBeNull()
  })

  afterEach(() => vi.restoreAllMocks())

  it('starts with the latest trades and asks for a day when one is picked', async () => {
    const spy = vi.spyOn(api, 'fetchTrades').mockResolvedValue([])
    open()
    await waitFor(() => expect(spy).toHaveBeenCalledWith(50, {}, 'TESTNET'))

    await userEvent.click(screen.getByRole('button', { name: 'Yesterday' }))

    expect(await screen.findByText(/No trades finished yesterday/)).toBeInTheDocument()
    expect(spy).toHaveBeenLastCalledWith(
      200,
      filterRange({ preset: 'yesterday' }, dayOf(Date.now())),
      'TESTNET',
    )
  })

  it('opens on the dates in the address and waits for days in the right order', async () => {
    const spy = vi.spyOn(api, 'fetchTrades').mockResolvedValue([])
    open('/positions?dates=2026-12-20..2026-12-21')
    const range = { from: '2026-12-19T18:30:00.000Z', to: '2026-12-21T18:30:00.000Z' }
    await waitFor(() => expect(spy).toHaveBeenCalledWith(200, range, 'TESTNET'))

    fireEvent.change(screen.getByLabelText('To'), { target: { value: '2026-12-19' } })
    expect(screen.getByRole('alert')).toHaveTextContent('must not be after')
    expect(spy).toHaveBeenLastCalledWith(200, range, 'TESTNET')

    fireEvent.change(screen.getByLabelText('From'), { target: { value: '2026-12-19' } })
    await waitFor(() =>
      expect(spy).toHaveBeenLastCalledWith(
        200,
        { from: '2026-12-18T18:30:00.000Z', to: '2026-12-19T18:30:00.000Z' },
        'TESTNET',
      ),
    )
    expect(screen.queryByRole('alert')).toBeNull()
  })
})
