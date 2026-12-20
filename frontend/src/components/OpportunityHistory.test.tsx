import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen, fireEvent } from '@testing-library/react'
import { it, expect, vi, afterEach } from 'vitest'
import { sampleDay } from '../lib/dayReplay.fixture'
import { opportunityHistory } from '../lib/opportunityHistory'
import * as api from '../api/reportsApi'
import { OpportunityHistory } from './OpportunityHistory'

afterEach(() => vi.restoreAllMocks())
it('keeps recorded states separate from order outcomes and ignores unlinked or foreign rows', () => {
  const day = sampleDay()
  const template = day.plans[0]
  day.plans = ['WAITING', 'EXPIRED', 'STOPPED_OUT_FIRST', 'REPLACED', 'FIRED', 'FUTURE'].map(
    (status, id) => ({ ...template, plan: { ...template.plan, id, status } }),
  )
  day.plans.push({ ...template, plan: { ...template.plan, symbol: 'BTCUSD' } })
  day.events = [
    { ...day.events[0], kind: 'ENTRY_MISSED', planId: null },
    { ...day.events[0], kind: 'ENTRY_MISSED', planId: 4 },
  ]
  const rows = opportunityHistory(day)
  expect(rows.map((r) => r.state)).toEqual([
    'Armed',
    'Expired',
    'Invalidated',
    'Replaced',
    'Confirmed',
    'Unknown',
  ])
  expect(rows.filter((r) => r.missed).map((r) => r.plan.id)).toEqual([4])
  expect(rows.some((r) => r.filled)).toBe(false)
})
function show() {
  render(
    <QueryClientProvider
      client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}
    >
      <OpportunityHistory symbol="XAUTUSD" />
    </QueryClientProvider>,
  )
}
it('displays entry separately and filters without inferring missed orders', async () => {
  const fetch = vi
    .spyOn(api, 'fetchDayReplay')
    .mockImplementation(async (_, date) => ({ ...sampleDay(), date }))
  show()
  expect(await screen.findByText('Entry recorded')).toBeInTheDocument()
  expect(screen.getByText(/Confirmed/, { selector: 'strong' })).toBeInTheDocument()
  fireEvent.change(screen.getByLabelText('Opportunity state'), { target: { value: 'Missed' } })
  expect(screen.queryByText('Entry recorded')).toBeNull()
  expect(fetch).toHaveBeenCalledTimes(1)
})
it('does not display another markets snapshot', async () => {
  vi.spyOn(api, 'fetchDayReplay').mockImplementation(async (_, date) => ({
    ...sampleDay(),
    date,
    symbol: 'BTCUSD',
  }))
  show()
  expect(await screen.findByRole('alert')).toHaveTextContent('Plan history unavailable')
  expect(screen.queryByText('Entry recorded')).toBeNull()
})
