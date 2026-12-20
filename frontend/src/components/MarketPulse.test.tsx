import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen, fireEvent } from '@testing-library/react'
import { MemoryRouter } from 'react-router'
import { expect, it } from 'vitest'
import { LivePricesContext } from '../hooks/livePricesContext'
import { applyTicker } from '../lib/priceBook'
import { MarketPulse } from './MarketPulse'

function show(stale = false, gap = false) {
  const now = Date.parse('2026-12-05T12:00:00Z')
  const timestamp = new Date(now).toISOString()
  const book = applyTicker(
    {},
    {
      symbol: 'BTCUSD',
      timestamp,
      lastPrice: '102',
      markPrice: null,
      bestBid: null,
      bestAsk: null,
      volume24h: null,
      stale,
    },
  )
  const client = new QueryClient({ defaultOptions: { queries: { enabled: false } } })
  const history = Array.from({ length: 72 }, (_, i) => ({
    time: now / 1000 - (71 - i) * 300,
    open: '100',
    high: '103',
    low: '99',
    close: '101',
    volume: '100',
  }))
  if (gap) history.splice(25, 1)
  client.setQueryData(['market', 'candles', 'BTCUSD', '5m', 288], history)
  render(
    <QueryClientProvider client={client}>
      <LivePricesContext.Provider
        value={{
          book,
          connection: 'open',
          status: {
            state: 'CONNECTED',
            symbols: ['BTCUSD'],
            since: timestamp,
            lastTickAt: timestamp,
          },
          loadError: null,
        }}
      >
        <MemoryRouter>
          <MarketPulse now={now} />
        </MemoryRouter>
      </LivePricesContext.Provider>
    </QueryClientProvider>,
  )
}
it('switches price windows and supports close inspection without suggesting a partial return', () => {
  show()
  expect(screen.getByText('+2.00%')).toBeVisible()
  expect(screen.getByRole('link', { name: /Bitcoin/ })).toHaveAttribute('href', '/markets/BTCUSD')
  fireEvent.click(screen.getByRole('button', { name: '1H' }))
  const cursor = screen.getByRole('slider')
  expect(cursor).toHaveAttribute('max', '11')
  fireEvent.change(cursor, { target: { value: '0' } })
  expect(cursor.getAttribute('aria-valuetext')).toContain('101')
  fireEvent.click(screen.getByRole('button', { name: '24H' }))
  expect(screen.getByText(/Partial/)).toBeVisible()
  expect(screen.queryByText('+2.00%')).toBeNull()
})
it('labels stale quotes and suppresses the change', () => {
  show(true)
  expect(screen.getByText(/Last quote/)).toBeVisible()
  expect(screen.queryByText('+2.00%')).toBeNull()
})
it('does not draw across gaps', () => {
  show(false, true)
  expect(screen.getByText('Gap in candle history')).toBeVisible()
  expect(screen.queryByRole('slider')).toBeNull()
})
