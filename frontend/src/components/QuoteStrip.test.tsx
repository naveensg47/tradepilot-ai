import { render, screen } from '@testing-library/react'
import { describe, expect, it } from 'vitest'
import { QuoteStrip } from './QuoteStrip'
import { TimeframeTabs } from './TimeframeTabs'
import type { Ticker } from '../api/types'

const NOW = Date.parse('2026-12-21T10:00:30Z')
const ticker: Ticker = {
  symbol: 'XAUTUSD',
  lastPrice: '4310.5',
  markPrice: '4310.4',
  bestBid: '4310.2',
  bestAsk: '4310.8',
  volume24h: null,
  timestamp: '2026-12-21T10:00:28Z',
  stale: false,
}

describe('QuoteStrip', () => {
  it('shows bid, ask, spread, mark, age and both sources, and marks a forming candle', () => {
    render(
      <QuoteStrip
        ticker={ticker}
        feedUp
        tickSize="0.1"
        bars={[{ time: NOW / 1000 - 30, open: 1, high: 1, low: 1, close: 1, volume: 1 }]}
        timeframe="1m"
        candleSource={{ source: 'REAL_MARKET', label: 'Delta real market' }}
        now={NOW}
      />,
    )
    expect(screen.getByText(/^4,?310\.8$/)).toBeInTheDocument()
    expect(screen.getByText(/^4,?310\.2$/)).toBeInTheDocument()
    expect(screen.getByText('0.6')).toBeInTheDocument()
    expect(screen.getByTestId('quote-age')).toHaveTextContent('Quote 2 s ago')
    expect(screen.getByText(/Candles from Delta real market/)).toBeInTheDocument()
    expect(screen.getByTestId('forming-note')).toBeInTheDocument()
  })

  it('says when the quote is old or the spread is not sent, and a closed candle is not marked', () => {
    render(
      <QuoteStrip
        ticker={{ ...ticker, bestBid: null, timestamp: '2026-12-21T09:59:00Z' }}
        feedUp
        tickSize="0.1"
        bars={[{ time: NOW / 1000 - 120, open: 1, high: 1, low: 1, close: 1, volume: 1 }]}
        timeframe="1m"
        candleSource={undefined}
        now={NOW}
      />,
    )
    expect(screen.getByTestId('quote-age')).toHaveTextContent('Quote is old')
    expect(screen.getByText('not sent')).toBeInTheDocument()
    expect(screen.queryByTestId('forming-note')).toBeNull()
  })
})

describe('TimeframeTabs', () => {
  it('groups entry and big picture sizes and disables an unavailable size with its reason', () => {
    render(
      <TimeframeTabs value="5m" onChange={() => {}} unavailable={{ '3m': 'Not offered yet' }} />,
    )
    expect(screen.getByRole('group', { name: 'Entry' })).toHaveTextContent('1m3m5m')
    expect(screen.getByRole('group', { name: 'Big picture' })).toHaveTextContent('15m1h4h1D')
    expect(screen.getByRole('button', { name: '3m: Not offered yet' })).toBeDisabled()
  })
})
