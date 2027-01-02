import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen, within } from '@testing-library/react'
import { MemoryRouter } from 'react-router'
import { afterEach, describe, expect, it, vi } from 'vitest'
import * as api from '../api/autopilotApi'
import * as newsMoveApi from '../api/newsMoveApi'
import type { NewsImpact, NewsOutlook } from '../api/autopilotTypes'
import { LivePricesContext } from '../hooks/livePricesContext'
import type { LivePrices } from '../hooks/useLivePrices'
import { NewsPart } from './NewsPart'

const release = {
  time: '2026-12-10T13:30:00Z',
  symbol: 'BTCUSD',
  max15: 0.8,
  max60: 1,
  end60: -0.5,
  end240: 0.2,
}
const CPI: NewsImpact = {
  kind: 'CPI',
  label: 'US inflation (CPI)',
  level: 'BIG',
  markets: [
    {
      symbol: 'BTCUSD',
      count: 35,
      first15: 0.8,
      hour: 1,
      normalHour: 0.5,
      strongHour: 2,
      largest: release,
      upAfterHour: 21,
      level: 'BIG',
    },
  ],
  releases: [release],
}

/** Renders the tab with bitcoin at 50,000. */
function renderTab(outlook: NewsOutlook[] = []) {
  // The news trades have tests of their own.
  vi.spyOn(newsMoveApi, 'fetchNewsMove').mockReturnValue(new Promise(() => {}))
  vi.spyOn(api, 'fetchNewsOutlook').mockResolvedValue(outlook)
  const prices = {
    book: { BTCUSD: { ticker: { lastPrice: '50000' } } },
  } as unknown as LivePrices
  render(
    <QueryClientProvider
      client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}
    >
      <LivePricesContext value={prices}>
        <MemoryRouter>
          <NewsPart />
        </MemoryRouter>
      </LivePricesContext>
    </QueryClientProvider>,
  )
}

afterEach(() => vi.restoreAllMocks())

describe('NewsPart', () => {
  it('shows what the same news did before, in points at the price now', async () => {
    const soon = new Date(Date.now() + 3_600_000).toISOString()
    vi.spyOn(api, 'fetchNewsImpact').mockResolvedValue([CPI])
    vi.spyOn(api, 'fetchCalendarEvents').mockResolvedValue([
      { id: 1, title: 'US CPI m/m', eventTime: soon, impact: 'HIGH', source: 'FEED', kind: 'CPI' },
      { id: 2, title: 'US Fed Chair Speaks', eventTime: soon, impact: 'HIGH', source: 'FEED' },
    ])
    renderTab()

    const coming = within(await screen.findByRole('region', { name: 'Coming news' }))
    expect(await coming.findByText('US inflation (CPI)')).toBeInTheDocument()
    expect(coming.getByText('Big mover')).toBeInTheDocument()
    expect(coming.getAllByText('500 points')).not.toHaveLength(0)
    expect(
      coming.getByText('2.0 times a normal hour. One in five moved 1,000 points or more.'),
    ).toBeInTheDocument()
    expect(coming.getByText('Higher an hour later 21 of 35 times.')).toBeInTheDocument()
    expect(coming.getByText('then down 250 points')).toBeInTheDocument()
    expect(coming.getByText('No past moves measured for this news.')).toBeInTheDocument()
    expect(coming.getAllByText(/New trades wait until it is over/)).toHaveLength(2)
  })

  it('says which way either result usually sends prices', async () => {
    const soon = new Date(Date.now() + 3_600_000).toISOString()
    vi.spyOn(api, 'fetchNewsImpact').mockResolvedValue([CPI])
    vi.spyOn(api, 'fetchCalendarEvents').mockResolvedValue([
      { id: 1, title: 'US CPI m/m', eventTime: soon, impact: 'HIGH', source: 'FEED', kind: 'CPI' },
    ])
    const side = { releases: 30, middle15: 0 }
    renderTab([
      {
        title: 'US Core CPI m/m',
        time: soon,
        kind: 'CPI',
        forecast: '0.3%',
        previous: '0.2%',
        sides: [
          { ...side, symbol: 'BTCUSD', side: 'ABOVE', usual: 'DOWN', up15: 8, middle15: -0.28 },
          { ...side, symbol: 'XAUTUSD', side: 'ABOVE', usual: 'UNCLEAR', up15: 15 },
          { ...side, symbol: 'BTCUSD', side: 'BELOW', usual: 'UP', up15: 21, middle15: 0.3 },
        ],
      },
    ])

    expect(
      await screen.findByText('Core CPI m/m: forecast 0.3%, last time 0.2%'),
    ).toBeInTheDocument()
    expect(screen.getByText('usually down 140 points')).toBeInTheDocument()
    expect(screen.getByText('21 of 30 times')).toBeInTheDocument()
    expect(screen.getByText('usually up 150 points')).toBeInTheDocument()
    expect(screen.getByText('Gold: no clear direction')).toBeInTheDocument()
  })

  it('says when the next news appears if nothing is left this week', async () => {
    vi.spyOn(api, 'fetchNewsImpact').mockResolvedValue([CPI])
    vi.spyOn(api, 'fetchCalendarEvents').mockResolvedValue([])
    renderTab()

    expect(await screen.findByText(/Nothing more this week/)).toBeInTheDocument()
  })
})
