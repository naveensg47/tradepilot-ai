import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it, vi } from 'vitest'
import * as api from '../api/insightsApi'
import type { DailyReview } from '../api/insightsTypes'
import { MorningReportCard } from './MorningReportCard'

const review: DailyReview = {
  reviewDate: '2026-12-11',
  zone: 'Asia/Kolkata',
  calls: 6,
  wins: 4,
  losses: 2,
  netPoints: '23.5',
  summary: 'Gold buys at support worked; sells against the 1h trend lost.',
  lessons: ['Skip sells while 1h is rising.'],
  lessonsByAi: true,
  report: 'Full text',
  createdAt: '2026-12-12T00:30:00Z',
}

/** Renders the card with a fresh query cache. */
function renderCard() {
  render(
    <QueryClientProvider
      client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}
    >
      <MorningReportCard />
    </QueryClientProvider>,
  )
}

describe('MorningReportCard', () => {
  afterEach(() => vi.restoreAllMocks())

  it('shows yesterday in numbers, the summary and the lessons', async () => {
    vi.spyOn(api, 'fetchDailyReview').mockResolvedValue(review)
    renderCard()
    expect(await screen.findByText('+23.5')).toBeInTheDocument()
    expect(screen.getByText('Won').nextSibling).toHaveTextContent('4')
    expect(screen.getByText('Skip sells while 1h is rising.')).toBeInTheDocument()
    expect(screen.getByText('Lessons for today (by the AI)')).toBeInTheDocument()
  })

  it('offers to write one now when none exists yet', async () => {
    vi.spyOn(api, 'fetchDailyReview').mockResolvedValue(null)
    const run = vi.spyOn(api, 'runDailyReview').mockResolvedValue(review)
    renderCard()
    await userEvent.click(await screen.findByRole('button', { name: 'Review now' }))
    expect(run).toHaveBeenCalled()
    expect(await screen.findByText('+23.5')).toBeInTheDocument()
  })
})
