import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it, vi } from 'vitest'
import * as api from '../api/gamePlanApi'
import type { GamePlanCard as Card } from '../api/gamePlanTypes'
import { GamePlanCard } from './GamePlanCard'

const card: Card = {
  enabled: true,
  planTime: '07:00:00',
  planZone: 'Europe/London',
  nextRefreshAt: null,
  plan: {
    day: '2026-12-17',
    madeAt: '2026-12-17T07:00:00Z',
    written: true,
    unavailable: null,
    watch: 'US CPI decides gold today.',
    markets: [
      {
        symbol: 'XAUTUSD',
        lean: 'UP',
        why: 'Buyers held yesterday’s low twice.',
        levels: [{ price: '2650.5', label: 'yesterday’s low' }],
        ifUp: 'A buy on a close above 2,680.',
        ifDown: 'A buy if 2,650 holds.',
      },
    ],
    news: [{ name: 'US CPI', at: '2026-12-17T13:30:00Z' }],
    opens: [],
    skipped: [],
  },
}

/** Renders the card with a fresh query cache. */
function renderCard() {
  render(
    <QueryClientProvider
      client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}
    >
      <GamePlanCard />
    </QueryClientProvider>,
  )
}

describe('GamePlanCard', () => {
  afterEach(() => vi.restoreAllMocks())

  it('shows each market’s lean, key prices and plan, and today’s news', async () => {
    vi.spyOn(api, 'fetchGamePlan').mockResolvedValue(card)
    renderCard()
    expect(await screen.findByText('Leaning up')).toBeInTheDocument()
    expect(screen.getByText('yesterday’s low')).toBeInTheDocument()
    expect(screen.getByText('A buy on a close above 2,680.')).toBeInTheDocument()
    expect(screen.getByText('Big news today').nextSibling).toHaveTextContent(/^US CPI /)
    expect(screen.getByText('US CPI decides gold today.')).toBeInTheDocument()
  })

  it('says when the plan comes and asks for a new one on request', async () => {
    vi.spyOn(api, 'fetchGamePlan').mockResolvedValue({ ...card, plan: null })
    const refresh = vi.spyOn(api, 'refreshGamePlan').mockResolvedValue(card)
    renderCard()
    expect(await screen.findByText(/an hour before the London open/)).toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: 'New plan' }))
    expect(refresh).toHaveBeenCalled()
    expect(await screen.findByText('Leaning up')).toBeInTheDocument()
  })

  it('cannot ask again until the wait is over', async () => {
    vi.spyOn(api, 'fetchGamePlan').mockResolvedValue({
      ...card,
      nextRefreshAt: '2026-12-17T07:30:00Z',
    })
    renderCard()
    expect(await screen.findByRole('button', { name: 'New plan' })).toBeDisabled()
  })
})
