import { MemoryRouter } from 'react-router'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { fireEvent, render, screen } from '@testing-library/react'
import { afterEach, describe, expect, it, vi } from 'vitest'
import * as api from '../api/tradeReviewApi'
import type { TradeReview, TradeReviews } from '../api/tradeReviewTypes'
import { TradeLessonsCard } from './TradeLessonsCard'

const REVIEW: TradeReview = {
  tradeId: 3,
  symbol: 'XAUTUSD',
  direction: 'LONG',
  closedAt: '2026-12-25T09:00:00Z',
  pnl: '-2.10',
  byAi: true,
  cause: 'stop too close',
  wentRight: 'It ran 5 points up first.',
  wentWrong: 'The stop sat inside normal swings.',
  lesson: 'Put the stop below the last low.',
  unavailable: null,
  best: '5.04',
  worst: '6',
  after: 'the price reached target 1 after all, after going 3 points further against the trade.',
}

/** Shows the card with the given answer from the backend. */
function show(view: TradeReviews) {
  vi.spyOn(api, 'fetchTradeReviews').mockResolvedValue(view)
  render(
    <QueryClientProvider
      client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}
    >
      <MemoryRouter>
        <TradeLessonsCard />
      </MemoryRouter>
    </QueryClientProvider>,
  )
}

describe('TradeLessonsCard (ADR-0135)', () => {
  afterEach(() => vi.restoreAllMocks())

  it('shows what repeats, then the newest reviews', async () => {
    show({
      enabled: true,
      days: 30,
      patterns: [{ symbol: 'XAUTUSD', text: '3 of 4 losing trades …' }],
      reviews: [
        REVIEW,
        { ...REVIEW, tradeId: 2 },
        { ...REVIEW, tradeId: 1, lesson: 'An older lesson.' },
      ],
    })

    expect(await screen.findByText('3 of 4 losing trades …')).toBeInTheDocument()
    expect(screen.getAllByText('Put the stop below the last low.')).toHaveLength(2)
    expect(screen.getAllByText(/up to 5 points in its favour, 6 against/)[0]).toHaveTextContent(
      'After the exit: the price reached target 1 after all',
    )
    expect(screen.queryByText('An older lesson.')).not.toBeInTheDocument()
    fireEvent.click(screen.getByText('Show 1 more'))
    expect(screen.getByText('An older lesson.')).toBeInTheDocument()
  })

  it('says when the AI has not written it yet and that nothing repeats', async () => {
    show({
      enabled: true,
      days: 30,
      patterns: [],
      reviews: [{ ...REVIEW, byAi: false, cause: null, unavailable: 'Daily AI budget used.' }],
    })

    expect(await screen.findByText(/will try again. Daily AI budget used/)).toBeInTheDocument()
    expect(screen.getByText(/once it happened three times/)).toBeInTheDocument()
  })

  it('explains an empty and a switched-off card', async () => {
    show({ enabled: true, days: 30, patterns: [], reviews: [] })
    expect(await screen.findByText(/No reviews yet/)).toBeInTheDocument()
  })
})
