import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { act, renderHook, waitFor } from '@testing-library/react'
import type { ReactNode } from 'react'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import type { FeedStatus, Ticker } from '../api/types'
import { useLivePrices, type PriceEventSource } from './useLivePrices'

/** In-memory EventSource: the test decides when it opens, fails or emits events. */
class FakeEventSource implements PriceEventSource {
  onopen: ((event: Event) => void) | null = null
  onerror: ((event: Event) => void) | null = null
  closed = false
  private readonly listeners = new Map<string, (event: MessageEvent<string>) => void>()

  addEventListener(type: string, listener: (event: MessageEvent<string>) => void) {
    this.listeners.set(type, listener)
  }

  close() {
    this.closed = true
  }

  /** Simulates a named server-sent event. */
  emit(type: string, data: unknown) {
    this.listeners.get(type)?.(new MessageEvent(type, { data: JSON.stringify(data) }))
  }
}

const ticker = (lastPrice: string): Ticker => ({
  symbol: 'BTCUSD',
  lastPrice,
  markPrice: lastPrice,
  bestBid: null,
  bestAsk: null,
  volume24h: '1',
  timestamp: '2026-12-05T12:00:00Z',
  stale: false,
})

const status: FeedStatus = {
  state: 'CONNECTED',
  since: '2026-12-05T12:00:00Z',
  lastTickAt: null,
  symbols: ['BTCUSD'],
}

/** Wraps the hook in a fresh query client without retries. */
function wrapper({ children }: { children: ReactNode }) {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  return <QueryClientProvider client={client}>{children}</QueryClientProvider>
}

describe('useLivePrices', () => {
  let source: FakeEventSource
  const factory = () => {
    source = new FakeEventSource()
    return source
  }

  beforeEach(() => {
    vi.stubGlobal(
      'fetch',
      vi.fn(async (url: string) =>
        Response.json(url.endsWith('/tickers') ? [ticker('100')] : status),
      ),
    )
  })

  afterEach(() => {
    vi.unstubAllGlobals()
  })

  it('loads the REST snapshot, then applies streamed ticks and status', async () => {
    const { result } = renderHook(() => useLivePrices(factory), { wrapper })

    await waitFor(() => expect(result.current.book.BTCUSD?.ticker.lastPrice).toBe('100'))
    expect(result.current.connection).toBe('connecting')

    act(() => {
      source.onopen?.(new Event('open'))
      source.emit('ticker', ticker('101'))
      source.emit('status', { ...status, state: 'RECONNECTING' })
    })

    expect(result.current.connection).toBe('open')
    expect(result.current.book.BTCUSD).toMatchObject({ direction: 'up', changeCount: 1 })
    expect(result.current.status?.state).toBe('RECONNECTING')
  })

  it('reports a broken stream and closes it on unmount', async () => {
    const { result, unmount } = renderHook(() => useLivePrices(factory), { wrapper })

    act(() => source.onerror?.(new Event('error')))
    expect(result.current.connection).toBe('error')

    unmount()
    expect(source.closed).toBe(true)
  })
})
