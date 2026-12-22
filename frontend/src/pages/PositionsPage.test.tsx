import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { fireEvent, render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import * as api from '../api/autopilotApi'
import { dayOf, filterRange } from '../lib/dateFilter'
import { PositionsPage } from './PositionsPage'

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
  })
  afterEach(() => vi.restoreAllMocks())

  it('starts with the latest trades and asks for a day when one is picked', async () => {
    const spy = vi.spyOn(api, 'fetchTrades').mockResolvedValue([])
    open()
    await waitFor(() => expect(spy).toHaveBeenCalledWith(50, {}))

    await userEvent.click(screen.getByRole('button', { name: 'Yesterday' }))

    expect(await screen.findByText(/No trades finished yesterday/)).toBeInTheDocument()
    expect(spy).toHaveBeenLastCalledWith(
      200,
      filterRange({ preset: 'yesterday' }, dayOf(Date.now())),
    )
  })

  it('opens on the dates in the address and waits for days in the right order', async () => {
    const spy = vi.spyOn(api, 'fetchTrades').mockResolvedValue([])
    open('/positions?dates=2026-12-20..2026-12-21')
    const range = { from: '2026-12-19T18:30:00.000Z', to: '2026-12-21T18:30:00.000Z' }
    await waitFor(() => expect(spy).toHaveBeenCalledWith(200, range))

    fireEvent.change(screen.getByLabelText('To'), { target: { value: '2026-12-19' } })
    expect(screen.getByRole('alert')).toHaveTextContent('must not be after')
    expect(spy).toHaveBeenLastCalledWith(200, range)

    fireEvent.change(screen.getByLabelText('From'), { target: { value: '2026-12-19' } })
    await waitFor(() =>
      expect(spy).toHaveBeenLastCalledWith(200, {
        from: '2026-12-18T18:30:00.000Z',
        to: '2026-12-19T18:30:00.000Z',
      }),
    )
    expect(screen.queryByRole('alert')).toBeNull()
  })
})
