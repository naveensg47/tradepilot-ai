import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it, vi } from 'vitest'
import type { Ticker } from '../api/types'
import { applyTicker } from '../lib/priceBook'
import { PriceCard } from './PriceCard'

const NOW = Date.parse('2026-12-05T12:00:00Z')

const base: Ticker = {
  symbol: 'BTCUSD',
  lastPrice: '67000.5',
  markPrice: '67001.25',
  bestBid: '67000',
  bestAsk: '67001',
  volume24h: '1520',
  timestamp: '2026-12-05T11:59:58Z',
  stale: false,
}

describe('PriceCard', () => {
  it('shows formatted prices, spread and age', () => {
    const state = applyTicker({}, base).BTCUSD
    render(<PriceCard state={state} selected={false} onSelect={() => {}} nowMillis={NOW} />)

    expect(screen.getByTestId('last-price')).toHaveTextContent('67,000.5')
    expect(screen.getByText('Bitcoin')).toBeInTheDocument()
    expect(screen.getByText('67,001.25')).toBeInTheDocument()
    expect(screen.getByText('67,000 / 67,001')).toBeInTheDocument()
    expect(screen.getByText('1')).toBeInTheDocument()
    expect(screen.getByText('2 s ago')).toBeInTheDocument()
    expect(screen.queryByText('Stale')).not.toBeInTheDocument()
    expect(screen.getByTestId('feed-delay')).toHaveTextContent('—')
  })

  it('shows the feed delay of a live update', () => {
    const state = applyTicker({}, base, Date.parse(base.timestamp!) + 85).BTCUSD
    render(<PriceCard state={state} selected={false} onSelect={() => {}} nowMillis={NOW} />)

    expect(screen.getByTestId('feed-delay')).toHaveTextContent('85 ms')
  })

  it('rounds prices to the tick size', () => {
    const state = applyTicker({}, { ...base, markPrice: '46460.57075073' }).BTCUSD
    render(
      <PriceCard
        state={state}
        selected={false}
        onSelect={() => {}}
        nowMillis={NOW}
        tickSize="0.5"
      />,
    )
    expect(screen.getByText('46,460.5')).toBeInTheDocument()
  })

  it('colours and flashes a rising price and marks stale data', () => {
    const book = applyTicker(applyTicker({}, base), { ...base, lastPrice: '67010', stale: true })
    render(<PriceCard state={book.BTCUSD} selected onSelect={() => {}} nowMillis={NOW} />)

    expect(screen.getByTestId('last-price')).toHaveClass('text-emerald-400', 'flash-up')
    expect(screen.getByText('Stale')).toBeInTheDocument()
  })

  it('labels gold and shows an unknown symbol without a name', () => {
    const gold = applyTicker({}, { ...base, symbol: 'XAUTUSD', lastPrice: '3650.12' }).XAUTUSD
    const { rerender } = render(
      <PriceCard state={gold} selected={false} onSelect={() => {}} nowMillis={NOW} />,
    )
    expect(screen.getByText('Gold (Tether Gold)')).toBeInTheDocument()
    expect(screen.getByTestId('last-price')).toHaveTextContent('3,650.12')

    const other = applyTicker({}, { ...base, symbol: 'SOLUSD' }).SOLUSD
    rerender(<PriceCard state={other} selected={false} onSelect={() => {}} nowMillis={NOW} />)
    expect(screen.getByText('SOLUSD')).toBeInTheDocument()
  })

  it('reports clicks with its symbol', async () => {
    const onSelect = vi.fn()
    render(
      <PriceCard
        state={applyTicker({}, base).BTCUSD}
        selected={false}
        onSelect={onSelect}
        nowMillis={NOW}
      />,
    )

    await userEvent.click(screen.getByRole('button'))

    expect(onSelect).toHaveBeenCalledWith('BTCUSD')
  })
})
