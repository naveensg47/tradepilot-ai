import { render, screen } from '@testing-library/react'
import { describe, expect, it } from 'vitest'
import type { MarketNews } from '../api/types'
import { NO_NEWS_TEXT } from '../lib/news'
import { NewsPanel } from './NewsPanel'

const NEWS: MarketNews = {
  symbol: 'BTCUSD',
  headlines: [
    {
      title: 'Bitcoin ETF inflows hit a weekly record',
      source: 'CoinDesk',
      url: 'https://example.test/a',
      publishedAt: '2026-12-09T11:50:00Z',
    },
  ],
  fearGreed: {
    value: 22,
    label: 'Extreme Fear',
    asOf: '2026-12-09T00:00:00Z',
    attribution: 'Alternative.me',
    attributionUrl: 'https://alternative.me/crypto/',
  },
  upcomingEvents: [{ title: 'US CPI m/m', eventTime: '2099-01-01T13:30:00Z' }],
}

describe('NewsPanel', () => {
  it('shows big news, the mood with its credit and safe headline links', () => {
    render(<NewsPanel news={NEWS} />)

    expect(screen.getByText(/US CPI m\/m/)).toBeInTheDocument()
    expect(screen.getByText('Extreme fear (22/100)')).toBeInTheDocument()
    expect(screen.getByRole('meter', { name: 'Fear and Greed Index' })).toHaveAttribute(
      'aria-valuenow',
      '22',
    )
    expect(screen.getByRole('link', { name: 'Alternative.me' })).toBeInTheDocument()
    const link = screen.getByRole('link', { name: 'Bitcoin ETF inflows hit a weekly record' })
    expect(link).toHaveAttribute('rel', 'noopener noreferrer')
    expect(link).toHaveAttribute('target', '_blank')
  })

  it('says plainly when there is no news', () => {
    render(
      <NewsPanel
        news={{ symbol: 'XAUTUSD', headlines: [], fearGreed: null, upcomingEvents: [] }}
      />,
    )

    expect(screen.getByText(NO_NEWS_TEXT)).toBeInTheDocument()
  })

  it('stays quiet while loading', () => {
    render(<NewsPanel news={undefined} loading />)

    expect(screen.queryByText(NO_NEWS_TEXT)).not.toBeInTheDocument()
  })
})
