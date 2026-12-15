import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router'
import { afterEach, describe, expect, it, vi } from 'vitest'
import * as api from '../api/reportsApi'
import { sampleDay } from '../lib/dayReplay.fixture'
import { DayReplayPage } from './DayReplayPage'

// The chart draws on a canvas, which jsdom lacks; the frame maths is tested in dayReplay.test.ts.
vi.mock('../components/CandleChart', () => ({
  CandleChart: ({ title, bars }: { title: string; bars: unknown[] }) => (
    <div data-testid="candle-chart">
      {title} · {bars.length} candles
    </div>
  ),
}))

function renderPage() {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  return render(
    <QueryClientProvider client={client}>
      <MemoryRouter>
        <DayReplayPage />
      </MemoryRouter>
    </QueryClientProvider>,
  )
}

describe('DayReplayPage', () => {
  afterEach(() => vi.restoreAllMocks())

  it('loads a day and steps through its moments', async () => {
    const fetch = vi.spyOn(api, 'fetchDayReplay').mockResolvedValue(sampleDay())
    const user = userEvent.setup()
    renderPage()

    await user.click(screen.getByRole('button', { name: 'Load day' }))

    expect(await screen.findByTestId('candle-chart')).toHaveTextContent('2026-12-14 · 10 candles')
    expect(fetch).toHaveBeenCalledWith('XAUTUSD', expect.stringMatching(/^\d{4}-\d{2}-\d{2}$/))
    expect(screen.getByText('Buy took profit at 2662: +$24.00.')).toBeInTheDocument()
    expect(screen.getByText(/If left to run: would have won/)).toBeInTheDocument()

    await user.click(screen.getByRole('button', { name: /Next moment/ }))

    expect(screen.getByTestId('candle-chart')).toHaveTextContent('70 candles')
    expect(screen.getByLabelText('Replay time')).toHaveTextContent('01:10 IST')
  })

  it('explains a day that cannot be replayed', async () => {
    vi.spyOn(api, 'fetchDayReplay').mockRejectedValue(new Error('That day has not happened yet.'))
    const user = userEvent.setup()
    renderPage()

    await user.click(screen.getByRole('button', { name: 'Load day' }))

    expect(await screen.findByText('That day has not happened yet.')).toBeInTheDocument()
  })
})
