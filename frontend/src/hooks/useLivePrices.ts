import { useQuery } from '@tanstack/react-query'
import { useEffect, useReducer, useState } from 'react'
import { fetchFeedStatus, fetchTickers, PRICE_STREAM_URL } from '../api/marketApi'
import type { FeedStatus, Ticker } from '../api/types'
import { applyTicker, applyTickers, type PriceBook } from '../lib/priceBook'

/** State of the browser's own connection to the backend stream. */
export type StreamConnection = 'connecting' | 'open' | 'error'

/** Minimal part of the browser EventSource API that the hook uses; lets tests pass a fake. */
export interface PriceEventSource {
  onopen: ((event: Event) => void) | null
  onerror: ((event: Event) => void) | null
  addEventListener(type: string, listener: (event: MessageEvent<string>) => void): void
  close(): void
}

/** Creates the event source; the default uses the browser's EventSource. */
export type EventSourceFactory = (url: string) => PriceEventSource

const browserEventSource: EventSourceFactory = (url) =>
  new EventSource(url) as unknown as PriceEventSource

/** What the hook returns to components. */
export interface LivePrices {
  book: PriceBook
  status: FeedStatus | undefined
  connection: StreamConnection
  /** Error of the initial REST load, if the backend could not be reached at all. */
  loadError: Error | null
}

/** Actions understood by the price book reducer. */
type BookAction =
  { type: 'snapshot'; tickers: Ticker[] } | { type: 'tick'; ticker: Ticker; receivedAt: number }

/** Reducer that keeps the price book; pure, so React can replay it safely. */
function bookReducer(book: PriceBook, action: BookAction): PriceBook {
  return action.type === 'snapshot'
    ? applyTickers(book, action.tickers)
    : applyTicker(book, action.ticker, action.receivedAt)
}

/**
 * Live prices for the UI.
 *
 * 1. Loads the current prices and feed status over REST with TanStack Query (fast first paint,
 *    cached, retried).
 * 2. Opens a server-sent event stream and applies every `ticker` and `status` event as it arrives
 *    (several per second per instrument since ADR-0020), recording each update's delay.
 * 3. While the stream is down, falls back to polling REST every 10 seconds. The browser's
 *    EventSource reconnects on its own; the backend then resends a full snapshot.
 *
 * @param createEventSource factory for the stream, replaced in tests
 */
export function useLivePrices(
  createEventSource: EventSourceFactory = browserEventSource,
): LivePrices {
  const [book, dispatch] = useReducer(bookReducer, {})
  const [streamStatus, setStreamStatus] = useState<FeedStatus>()
  const [connection, setConnection] = useState<StreamConnection>('connecting')
  const polling = connection !== 'open' ? 10_000 : false

  const tickersQuery = useQuery({
    queryKey: ['market', 'tickers'],
    queryFn: fetchTickers,
    refetchInterval: polling,
  })
  const statusQuery = useQuery({
    queryKey: ['market', 'status'],
    queryFn: fetchFeedStatus,
    refetchInterval: polling,
  })

  useEffect(() => {
    if (tickersQuery.data) {
      dispatch({ type: 'snapshot', tickers: tickersQuery.data })
    }
  }, [tickersQuery.data])

  useEffect(() => {
    const source = createEventSource(PRICE_STREAM_URL)
    source.onopen = () => setConnection('open')
    source.onerror = () => setConnection('error')
    source.addEventListener('ticker', (event) => {
      // Stamp the arrival time here, not in the reducer, so it measures the network and not React.
      dispatch({ type: 'tick', ticker: JSON.parse(event.data) as Ticker, receivedAt: Date.now() })
    })
    source.addEventListener('status', (event) => {
      setStreamStatus(JSON.parse(event.data) as FeedStatus)
    })
    return () => source.close()
  }, [createEventSource])

  return {
    book,
    status: streamStatus ?? statusQuery.data,
    connection,
    loadError: tickersQuery.error,
  }
}
