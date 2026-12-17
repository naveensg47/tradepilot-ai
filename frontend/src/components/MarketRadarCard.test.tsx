import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen } from '@testing-library/react'
import { afterEach, describe, expect, it, vi } from 'vitest'
import * as api from '../api/marketApi'
import type { MarketRadar } from '../api/types'
import { MarketRadarCard } from './MarketRadarCard'

const radar: MarketRadar = {
  symbol: 'XAUTUSD',
  at: '2026-12-17T09:07:30Z',
  frames: [
    { timeframe: '1m', bars: 239, structure: 'rising', readable: true, missing: [] },
    {
      timeframe: '3m',
      bars: 79,
      structure: 'rising',
      readable: true,
      missing: [
        '1 3m bar(s) skipped because a 1m candle is missing (latest: 2026-12-17T08:30:00Z).',
      ],
    },
    { timeframe: '5m', bars: 120, structure: 'falling', readable: true, missing: [] },
  ],
  setups: [
    {
      direction: 'SHORT',
      kind: 'LIQUIDITY_SWEEP',
      timeframes: ['1m', '3m'],
      stop: '2650.25',
      target: null,
      reason: 'Swept the high and closed back below.',
    },
  ],
  mixed: false,
  complete: false,
}

/** Renders the card with a fresh query cache. */
function renderCard(symbol = 'XAUTUSD') {
  render(
    <QueryClientProvider
      client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}
    >
      <MarketRadarCard symbol={symbol} />
    </QueryClientProvider>,
  )
}

describe('MarketRadarCard', () => {
  afterEach(() => vi.restoreAllMocks())

  it('lists each setup once with its sizes and spells out missing candles', async () => {
    vi.spyOn(api, 'fetchMarketRadar').mockResolvedValue([radar])
    renderCard()
    expect(await screen.findByText('Sell · Stop sweep')).toBeInTheDocument()
    expect(screen.getByText('seen on 1m and 3m')).toBeInTheDocument()
    expect(screen.getByText(/Clear path/)).toBeInTheDocument()
    expect(screen.getByText(/Some candles are missing/)).toBeInTheDocument()
    expect(screen.getByText(/Missing: 1 3m bar\(s\) skipped/)).toBeInTheDocument()
    expect(screen.getByText(/does not trade it/)).toBeInTheDocument()
  })

  it('says when there is no setup and when the market is not read', async () => {
    vi.spyOn(api, 'fetchMarketRadar').mockResolvedValue([
      {
        ...radar,
        setups: [],
        complete: true,
        frames: radar.frames.map((f) => ({ ...f, missing: [] })),
      },
    ])
    renderCard()
    expect(await screen.findByText('No setup on 1m, 3m or 5m right now.')).toBeInTheDocument()
    expect(screen.getByText(/closed candles only/)).toBeInTheDocument()
  })

  it('shows an unread market plainly', async () => {
    vi.spyOn(api, 'fetchMarketRadar').mockResolvedValue([radar])
    renderCard('BTCUSD')
    expect(await screen.findByText('The radar does not read this market.')).toBeInTheDocument()
  })
})
