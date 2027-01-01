import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen } from '@testing-library/react'
import { MemoryRouter } from 'react-router'
import { afterEach, expect, it, vi } from 'vitest'
import * as news from '../api/newsMoveApi'
import * as range from '../api/rangeTrialApi'
import * as research from '../api/researchApi'
import { RunningTestsCard } from './RunningTestsCard'

afterEach(() => vi.restoreAllMocks())

it('keeps the dated tests when the app’s own trials cannot be loaded, and says so', async () => {
  vi.spyOn(news, 'fetchNewsMove').mockRejectedValue(new Error('down'))
  vi.spyOn(research, 'fetchStrategyLive').mockResolvedValue([])
  vi.spyOn(research, 'fetchAdopted').mockResolvedValue([])
  vi.spyOn(range, 'fetchRangeTrial').mockResolvedValue({
    enabled: true,
    parkedItself: false,
    closed: 3,
    won: 1,
    money: -4.2,
    resultR: -1.3,
    open: 0,
    parkAtR: 3,
    reviewAfter: 10,
    markets: [],
  })
  render(
    <QueryClientProvider
      client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}
    >
      <MemoryRouter>
        <RunningTestsCard now={Date.parse('2027-01-06T12:00:00Z')} />
      </MemoryRouter>
    </QueryClientProvider>,
  )
  expect(await screen.findByRole('link', { name: 'Sideways trial' })).toHaveAttribute(
    'href',
    '/positions',
  )
  expect(await screen.findByText(/Could not load all/)).toBeInTheDocument()
  expect(screen.getByText('Exit test')).toBeInTheDocument()
  expect(screen.getAllByText('Day 3 of 119')).toHaveLength(3)
  expect(screen.queryByText(/4\.20/)).not.toBeInTheDocument()
})
