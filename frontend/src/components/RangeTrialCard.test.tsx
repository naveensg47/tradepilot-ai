import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it, vi } from 'vitest'
import * as api from '../api/rangeTrialApi'
import type { RangeTrial } from '../api/rangeTrialTypes'
import { RangeTrialCard } from './RangeTrialCard'

const NEW: RangeTrial = {
  enabled: true,
  parkedItself: false,
  closed: 0,
  won: 0,
  money: 0,
  resultR: 0,
  open: 0,
  parkAtR: 3,
  reviewAfter: 10,
  markets: [
    { symbol: 'BTCUSD', note: 'Not sideways right now, so it waits.' },
    { symbol: 'XAUTUSD', note: null },
  ],
}

/** Shows the card with the given answer from the backend. */
function show(view: RangeTrial) {
  vi.spyOn(api, 'fetchRangeTrial').mockResolvedValue(view)
  render(
    <QueryClientProvider
      client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}
    >
      <RangeTrialCard />
    </QueryClientProvider>,
  )
}

describe('RangeTrialCard (ADR-0146)', () => {
  afterEach(() => vi.restoreAllMocks())

  it('says before the first trade what parks it and when to decide', async () => {
    show(NEW)
    expect(await screen.findByText(/No closed trades yet/)).toHaveTextContent(
      'parks itself after losing 3 times what one trade risks. Decide after 10 trades.',
    )
    expect(screen.getByText('Not sideways right now, so it waits.')).toBeInTheDocument()
    expect(screen.getByText('First check at the next quarter of an hour.')).toBeInTheDocument()
  })

  it('shows its own results', async () => {
    show({ ...NEW, closed: 4, won: 3, money: 1.25, resultR: 0.84, open: 1 })
    expect(await screen.findByText(/3 of 4 trades won/)).toHaveTextContent(
      /a gain of 0\.8 times what one trade risks .*1\.25.* One is running now\./,
    )
  })

  it('asks for a decision after enough trades', async () => {
    show({ ...NEW, closed: 10, won: 4, money: -2, resultR: -1.5 })
    expect(await screen.findByText(/Time to decide/)).toBeInTheDocument()
    expect(screen.getByText(/a loss of 1\.5 times/)).toBeInTheDocument()
  })

  it('says when it parked itself', async () => {
    show({ ...NEW, enabled: false, parkedItself: true, closed: 5, won: 1, resultR: -3.1 })
    expect(await screen.findByText(/It parked itself after losing 3 times/)).toBeInTheDocument()
    expect(screen.getByRole('switch')).not.toBeChecked()
  })

  it('parks with one tap', async () => {
    const save = vi.spyOn(api, 'setRangeTrial').mockResolvedValue({ ...NEW, enabled: false })
    show(NEW)
    await userEvent.click(await screen.findByRole('switch', { name: 'Start new ones' }))
    expect(save.mock.calls[0][0]).toBe(false)
    expect(await screen.findByText(/^Parked\./)).toBeInTheDocument()
  })

  it('keeps the old state and says so when saving fails', async () => {
    vi.spyOn(api, 'setRangeTrial').mockRejectedValue(new Error('down'))
    show(NEW)
    await userEvent.click(await screen.findByRole('switch'))
    expect(await screen.findByRole('alert')).toHaveTextContent('Could not save')
    expect(screen.getByRole('switch')).toBeChecked()
  })
})
