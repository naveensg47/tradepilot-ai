import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen } from '@testing-library/react'
import { MemoryRouter } from 'react-router'
import { afterEach, expect, it, vi } from 'vitest'
import * as calendar from '../api/autopilotApi'
import type { CalendarEvent } from '../api/autopilotTypes'
import * as api from '../api/closedNewsApi'
import { NewsNowCard } from './NewsNowCard'

const NOW = Date.parse('2027-01-04T02:00:00Z')
const NIFTY: api.ShutMarket = {
  market: {
    key: 'NIFTY50',
    name: 'Nifty 50',
    closedAt: '2027-01-01T10:00:00Z',
    opensAt: '2027-01-04T03:45:00Z',
  },
  moves: [
    { market: 'US_SHARES', percent: -2, trading: true },
    { market: 'OIL', percent: 9.6, trading: false },
  ],
  opening: { side: 'LOWER', percent: -0.64, right: 41, judged: 50 },
  clearerAt: null,
}
const STORY: api.NewsStory = {
  topic: 'iran',
  headline: {
    title: 'Oil jumps after strikes on Iran',
    source: 'Reuters',
    url: 'https://news.test/1',
    publishedAt: '2027-01-02T12:00:00Z',
  },
  publishers: 31,
  firstAt: '2027-01-02T00:00:00Z',
}

afterEach(() => vi.restoreAllMocks())

/** A calendar event some minutes from now. */
function event(title: string, minutes: number): CalendarEvent {
  const eventTime = new Date(NOW + minutes * 60_000).toISOString()
  return { id: minutes, title, eventTime, impact: 'HIGH', source: 'FEED' }
}

/** Shows the card. */
function show(closed: Partial<api.ClosedNews>, events: CalendarEvent[] = []) {
  vi.spyOn(calendar, 'fetchCalendarEvents').mockResolvedValue(events)
  vi.spyOn(api, 'fetchClosedNews').mockResolvedValue({
    since: '2027-01-01T10:00:00Z',
    stories: [],
    shut: [],
    ...closed,
  })
  render(
    <QueryClientProvider
      client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}
    >
      <MemoryRouter>
        <NewsNowCard markets={['NIFTY50']} now={NOW} />
      </MemoryRouter>
    </QueryClientProvider>,
  )
}

it('lists only the news of the next 2 hours', async () => {
  show({}, [event('US Jobs', 90), event('US CPI', 180)])

  expect(await screen.findByText('US Jobs')).toBeInTheDocument()
  expect(screen.queryByText(/US CPI/)).not.toBeInTheDocument()
})

it('names the next news when nothing is due soon', async () => {
  show({}, [event('US CPI', 180)])

  expect(await screen.findByText(/No US news due in the next 2 hours\. Next: US CPI/)).toBeVisible()
  expect(await screen.findByText(/No big story since/)).toBeVisible()
})

it('tells what happened while the market was shut and where it may open', async () => {
  show({ stories: [STORY], shut: [NIFTY] })

  expect(
    await screen.findByRole('link', { name: 'Oil jumps after strikes on Iran' }),
  ).toHaveAttribute('href', 'https://news.test/1')
  expect(screen.getByText(/31 publishers/)).toBeInTheDocument()
  expect(screen.getByText('lower, about 0.6%').closest('p')).toHaveTextContent(
    'The side was right 41 of 50 times.',
  )
  expect(screen.getByText(/US share futures −2\.0% · Oil \+9\.6% \(shut now\)/)).toBeVisible()
})

it('does not guess before US futures trade again', async () => {
  show({ shut: [{ ...NIFTY, opening: null, clearerAt: '2027-01-03T23:00:00Z' }] })

  expect(await screen.findByText(/Too early to say where/)).toBeVisible()
  expect(screen.queryByText(/Likely to open/)).not.toBeInTheDocument()
})
