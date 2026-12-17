import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router'
import { afterEach, describe, expect, it, vi } from 'vitest'
import * as api from '../api/autopilotApi'
import type { DisciplineSettingsResponse } from '../api/autopilotTypes'
import { DisciplineSettingsPage } from './DisciplineSettingsPage'

/** Risk per trade 1% with 3% waiting for midnight, and trades per day 4 with nothing waiting. */
const settings: DisciplineSettingsResponse = {
  settings: [
    {
      key: 'riskPct',
      label: 'Risk per trade (% of balance)',
      value: '1',
      min: '0.1',
      max: '50',
      stricter: 'LOWER',
      pendingValue: '3',
      pendingAppliesAt: '2026-12-16T18:30:00Z',
    },
    {
      key: 'maxTradesPerDay',
      label: 'Trades per day',
      value: '4',
      min: '1',
      max: '50',
      stricter: 'LOWER',
      pendingValue: null,
      pendingAppliesAt: null,
      whole: true,
    },
  ],
  tightened: [],
  nextReset: '2026-12-16T18:30:00Z',
}

/** Renders the page with a fresh query cache. */
function renderPage() {
  render(
    <QueryClientProvider
      client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}
    >
      <MemoryRouter>
        <DisciplineSettingsPage />
      </MemoryRouter>
    </QueryClientProvider>,
  )
}

describe('DisciplineSettingsPage limits (R04)', () => {
  afterEach(() => vi.restoreAllMocks())

  it('saving another limit leaves the waiting change alone', async () => {
    vi.spyOn(api, 'fetchDisciplineSettings').mockResolvedValue(settings)
    vi.spyOn(api, 'fetchCalendarEvents').mockResolvedValue([])
    const save = vi.spyOn(api, 'updateDisciplineSettings').mockResolvedValue(settings)
    renderPage()

    expect(await screen.findByLabelText(/Risk per trade/)).toHaveProperty('value', '3')
    const trades = screen.getByLabelText(/Trades per day/)
    await userEvent.clear(trades)
    await userEvent.type(trades, '3')
    await userEvent.click(screen.getByRole('button', { name: 'Save' }))

    expect(save.mock.calls[0][0]).toEqual({ maxTradesPerDay: 3 })
  })

  it('withdraws a waiting change only when it is set back to the value in force', async () => {
    vi.spyOn(api, 'fetchDisciplineSettings').mockResolvedValue(settings)
    vi.spyOn(api, 'fetchCalendarEvents').mockResolvedValue([])
    const save = vi.spyOn(api, 'updateDisciplineSettings').mockResolvedValue(settings)
    renderPage()

    const risk = await screen.findByLabelText(/Risk per trade/)
    expect(screen.getByRole('button', { name: 'Save' })).toHaveProperty('disabled', true)
    await userEvent.clear(risk)
    await userEvent.type(risk, '1')
    expect(screen.getByText('Withdraws the waiting change')).toBeTruthy()
    await userEvent.click(screen.getByRole('button', { name: 'Save' }))

    expect(save.mock.calls[0][0]).toEqual({ riskPct: 1 })
  })

  it('refuses a fraction for a count', async () => {
    vi.spyOn(api, 'fetchDisciplineSettings').mockResolvedValue(settings)
    vi.spyOn(api, 'fetchCalendarEvents').mockResolvedValue([])
    renderPage()

    const trades = await screen.findByLabelText(/Trades per day/)
    await userEvent.clear(trades)
    await userEvent.type(trades, '2.5')

    expect(screen.getByText('Not allowed')).toBeTruthy()
    expect(screen.getByRole('button', { name: 'Save' })).toHaveProperty('disabled', true)
  })
})
