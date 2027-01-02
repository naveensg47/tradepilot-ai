import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it, vi } from 'vitest'
import * as api from '../api/multiDayApi'
import type { MultiDay } from '../api/multiDayTypes'
import { MultiDayCard } from './MultiDayCard'

const ON: MultiDay = {
  enabled: true,
  maxOpen: 1,
  markets: [
    {
      symbol: 'XAUTUSD',
      buyAbove: 3650,
      sellBelow: 3540,
      note: 'Still waiting for one of these prices.',
    },
    { symbol: 'BTCUSD', buyAbove: null, sellBelow: null, startsInPauses: true, note: null },
  ],
}

/** Shows the card with the given answer from the backend. */
function show(view: MultiDay) {
  vi.spyOn(api, 'fetchMultiDay').mockResolvedValue(view)
  render(
    <QueryClientProvider
      client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}
    >
      <MultiDayCard />
    </QueryClientProvider>,
  )
}

describe('MultiDayCard (ADR-0130)', () => {
  afterEach(() => vi.restoreAllMocks())

  it('shows what each market waits for and why nothing started', async () => {
    show(ON)
    expect(await screen.findByText(/Buys above 3,650.* · Sells below 3,540/)).toBeInTheDocument()
    expect(screen.getByText('Still waiting for one of these prices.')).toBeInTheDocument()
    expect(screen.getByText('First check at the next full hour.')).toBeInTheDocument()
    expect(screen.getByText('testnet only')).toBeInTheDocument()
    expect(screen.getByText(/Only one runs at a time/)).toBeInTheDocument()
    expect(
      screen.getByText(/Bitcoin trades may also start at weekends and on holidays/),
    ).toBeInTheDocument()
  })

  it('switches off and says a running trade goes on', async () => {
    const save = vi.spyOn(api, 'setMultiDay').mockResolvedValue({ ...ON, enabled: false })
    show(ON)
    await userEvent.click(await screen.findByRole('switch', { name: 'Start new ones' }))
    expect(save.mock.calls[0][0]).toBe(false)
    expect(await screen.findByText(/keeps its stop and target/)).toBeInTheDocument()
    expect(screen.getByRole('switch')).not.toBeChecked()
  })

  it('keeps the old state and says so when saving fails', async () => {
    vi.spyOn(api, 'setMultiDay').mockRejectedValue(new Error('down'))
    show(ON)
    await userEvent.click(await screen.findByRole('switch'))
    expect(await screen.findByRole('alert')).toHaveTextContent('Could not save')
    expect(screen.getByRole('switch')).toBeChecked()
  })
})
