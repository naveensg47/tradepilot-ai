import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it, vi } from 'vitest'
import * as api from '../api/newsMoveApi'
import type { NewsMove } from '../api/newsMoveTypes'
import { NewsMoveCard } from './NewsMoveCard'

const OFF: NewsMove = {
  enabled: false,
  parkedItself: false,
  closed: 0,
  won: 0,
  money: 0,
  resultR: 0,
  parkAtR: 3,
  reviewAfter: 10,
  readings: [],
}

/** Shows the card with the given answer from the backend. */
function show(view: NewsMove) {
  vi.spyOn(api, 'fetchNewsMove').mockResolvedValue(view)
  render(
    <QueryClientProvider
      client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}
    >
      <NewsMoveCard now={Date.parse('2027-01-14T00:00:00Z')} />
    </QueryClientProvider>,
  )
}

describe('NewsMoveCard (ADR-0168)', () => {
  afterEach(() => vi.restoreAllMocks())

  it('is switched on with one tap', async () => {
    const save = vi.spyOn(api, 'setNewsMove').mockResolvedValue({ ...OFF, enabled: true })
    show(OFF)
    expect(await screen.findByText('Off. No trade starts on big news.')).toBeInTheDocument()
    await userEvent.click(screen.getByRole('switch', { name: 'Trade big news' }))
    expect(save.mock.calls[0][0]).toBe(true)
    expect(await screen.findByRole('switch')).toBeChecked()
    expect(screen.queryByText(/^Off\./)).not.toBeInTheDocument()
  })

  it('shows its results and what happened at each release', async () => {
    show({
      ...OFF,
      enabled: true,
      closed: 3,
      won: 2,
      money: 1.25,
      resultR: 0.84,
      readings: [
        {
          releasedAt: '2027-01-13T13:30:00Z',
          kind: 'CPI',
          label: 'US inflation (CPI)',
          movePct: -0.2,
          traded: true,
          note: 'A sell was passed on to the safety checks.',
        },
        {
          releasedAt: '2027-01-08T13:30:00Z',
          kind: 'JOBS',
          label: 'US jobs report',
          movePct: null,
          traded: false,
          note: 'No fresh gold price at that moment, so nothing was traded.',
        },
      ],
    })
    expect(await screen.findByText(/2 of 3 trades won/)).toHaveTextContent(
      /a gain of 0\.8 times what one trade risks .*1\.25/,
    )
    expect(screen.getByText('-0.20% in 5 seconds')).toBeInTheDocument()
    expect(screen.getByText(/A sell was passed on/)).toBeInTheDocument()
    expect(screen.getByText(/No fresh gold price/)).toBeInTheDocument()
  })

  it('says when it switched itself off', async () => {
    show({ ...OFF, parkedItself: true, closed: 10, won: 3, resultR: -3.1 })
    expect(await screen.findByText(/Switched itself off after losing 3 times/)).toBeInTheDocument()
    expect(screen.getByText(/Time to decide/)).toBeInTheDocument()
  })

  it('keeps the old state and says so when saving fails', async () => {
    vi.spyOn(api, 'setNewsMove').mockRejectedValue(new Error('down'))
    show(OFF)
    await userEvent.click(await screen.findByRole('switch'))
    expect(await screen.findByRole('alert')).toHaveTextContent('Could not save')
    expect(screen.getByRole('switch')).not.toBeChecked()
  })
})
