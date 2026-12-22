import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import * as api from '../api/quietMarketsApi'
import type { QuietMarkets } from '../api/quietMarketsTypes'
import { QuietMarketsSettingsPage } from './QuietMarketsSettingsPage'

const view: QuietMarkets = {
  holidayMode: 'AUTO',
  weekendPrep: true,
  scalpToSwing: true,
  holiday: null,
  upcoming: [
    {
      name: 'Christmas Eve',
      action: 'HALF_SIZE',
      startsAt: '2026-12-23T22:00:00Z',
      endsAt: '2026-12-24T22:00:00Z',
    },
    {
      name: 'Christmas Day',
      action: 'PAUSE',
      startsAt: '2026-12-24T22:00:00Z',
      endsAt: '2026-12-25T22:00:00Z',
    },
  ],
  weekends: [
    {
      symbol: 'XAUTUSD',
      prepFrom: '2026-12-24T17:45:00Z',
      closesAt: '2026-12-24T18:45:00Z',
      reopensAt: '2026-12-27T23:00:00Z',
    },
  ],
}

/** Renders the page with a fresh query cache. */
function renderPage() {
  render(
    <QueryClientProvider
      client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}
    >
      <MemoryRouter>
        <QuietMarketsSettingsPage />
      </MemoryRouter>
    </QueryClientProvider>,
  )
}

describe('QuietMarketsSettingsPage', () => {
  beforeEach(() => {
    vi.spyOn(api, 'fetchQuietMarkets').mockResolvedValue(view)
    vi.spyOn(api, 'fetchWeekendPause').mockResolvedValue({
      enabled: true,
      window: 'Friday 17:00 to Sunday 18:00 (America/New_York)',
    })
  })
  afterEach(() => vi.restoreAllMocks())

  it('lists the next holidays with what happens, and gold’s next weekend', async () => {
    renderPage()

    const holidays = await screen.findByRole('list', { name: 'Next holidays' })
    expect(holidays.textContent).toContain('Christmas Eve · Half size')
    expect(holidays.textContent).toContain('Christmas Day · No new trades')
    expect(screen.getByRole('list', { name: 'Next weekend' }).textContent).toMatch(/Gold.*closes/)
  })

  it('saves only the switch that was changed', async () => {
    const change = vi
      .spyOn(api, 'changeQuietMarkets')
      .mockImplementation(async (c) => ({ ...view, ...c }))
    renderPage()

    await userEvent.click(await screen.findByLabelText(/Always pause/))
    expect(change.mock.calls[0][0]).toEqual({ holidayMode: 'PAUSE' })

    await userEvent.click(screen.getByLabelText('Let a strong scalp run on as a swing'))
    expect(change.mock.calls[1][0]).toEqual({ scalpToSwing: false })
  })

  it('switches the weekend pause', async () => {
    const set = vi
      .spyOn(api, 'setWeekendPause')
      .mockResolvedValue({ enabled: false, window: 'Friday 17:00 to Sunday 18:00' })
    renderPage()

    await userEvent.click(await screen.findByLabelText('No new trades at the weekend'))

    expect(set.mock.calls[0][0]).toBe(false)
  })

  it('says so when a change could not be saved', async () => {
    vi.spyOn(api, 'changeQuietMarkets').mockRejectedValue(new Error('offline'))
    renderPage()

    await userEvent.click(await screen.findByLabelText(/^Off/))

    expect((await screen.findByRole('alert')).textContent).toContain('Could not save')
  })
})
