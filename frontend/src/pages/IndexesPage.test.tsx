import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen } from '@testing-library/react'
import { MemoryRouter } from 'react-router'
import { afterEach, describe, expect, it, vi } from 'vitest'
import * as api from '../api/indexesApi'
import type { Indexes, IndexSuggestion } from '../api/indexesTypes'
import { IndexesPage } from './IndexesPage'
import { IndexResultsPage } from './IndexResultsPage'

const RUNNING: IndexSuggestion = {
  id: 2,
  market: 'NIFTY50',
  signalDay: '2027-01-04',
  side: 'BUY',
  state: 'RUNNING',
  stopPoints: 270,
  targetPoints: 540,
  lotSize: 65,
  entryDay: '2027-01-05',
  entry: 25200,
  stop: 24930,
  target: 25740,
  exitDay: null,
  exit: null,
  netPoints: null,
}

const VIEW: Indexes = {
  enabled: true,
  markets: [
    {
      key: 'NIFTY50',
      name: 'Nifty 50',
      lotSize: 65,
      last: 25300.4,
      lastDay: '2027-01-06',
      checkedAt: '2027-01-06T06:00:00Z',
      buyAbove: 25400,
      sellBelow: 24800,
      note: 'One suggestion at a time.',
    },
    {
      key: 'SENSEX',
      name: 'Sensex',
      lotSize: 25,
      last: 82228,
      lastDay: '2027-01-06',
      checkedAt: '2027-01-06T06:00:00Z',
      buyAbove: 82900,
      sellBelow: 81000,
      note: 'Waiting for a daily close beyond one of these prices.',
    },
  ],
  suggestions: [RUNNING],
}

/** Shows a page with an answer from the backend. */
function show(view: Indexes, page = <IndexesPage />) {
  vi.spyOn(api, 'fetchIndexes').mockResolvedValue(view)
  render(
    <QueryClientProvider
      client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}
    >
      <MemoryRouter>{page}</MemoryRouter>
    </QueryClientProvider>,
  )
}

describe('IndexesPage (ADR-0195)', () => {
  afterEach(() => vi.restoreAllMocks())

  it('shows the running trade with its rupees and what the other index waits for', async () => {
    show(VIEW)
    const nifty = await screen.findByRole('region', { name: 'Nifty 50' })
    expect(nifty).toHaveTextContent('Running since 5 Jan 2027')
    expect(nifty).toHaveTextContent('+100 points')
    expect(nifty).toHaveTextContent('24,930Risk ₹17,550')
    expect(nifty).toHaveTextContent('25,740Win ₹35,100')
    expect(screen.getByRole('region', { name: 'Sensex' })).toHaveTextContent(
      'Buy if a day closes above 82,900 · Sell if it closes below 81,000',
    )
    expect(screen.getByText(/No order is placed/)).toBeInTheDocument()
    expect(screen.queryByText(/Take one of them/)).not.toBeInTheDocument()
  })

  it('warns that both indexes the same way are one bet', async () => {
    show({
      ...VIEW,
      suggestions: [
        { ...RUNNING, state: 'WAITING', entry: null, entryDay: null, stop: null, target: null },
        { ...RUNNING, id: 3, market: 'SENSEX' },
      ],
    })
    expect(await screen.findByText(/Take one of them, not both/)).toBeInTheDocument()
    expect(screen.getByText('Starts when the market next opens')).toBeInTheDocument()
  })

  it('adds up what ended on the results page', async () => {
    const ended: IndexSuggestion = { ...RUNNING, id: 1, state: 'STOPPED', exitDay: '2026-12-30' }
    show(
      { ...VIEW, suggestions: [RUNNING, { ...ended, exit: 24930, netPoints: -300 }] },
      <IndexResultsPage />,
    )
    expect(await screen.findByRole('region', { name: 'Paper results' })).toHaveTextContent(
      '0 of 1 won, −₹19,500 with one futures lot each',
    )
  })

  it('says when nothing has ended yet', async () => {
    show(VIEW, <IndexResultsPage />)
    expect(await screen.findByText('No suggestion has ended yet.')).toBeInTheDocument()
  })

  it('says when it cannot load', async () => {
    vi.spyOn(api, 'fetchIndexes').mockRejectedValue(new Error('down'))
    render(
      <QueryClientProvider
        client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}
      >
        <MemoryRouter>
          <IndexesPage />
        </MemoryRouter>
      </QueryClientProvider>,
    )
    expect(await screen.findByRole('alert')).toHaveTextContent('Could not load')
  })
})
