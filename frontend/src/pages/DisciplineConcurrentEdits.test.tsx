import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { act, render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router'
import { afterEach, expect, it, vi } from 'vitest'
import * as api from '../api/autopilotApi'
import type { DisciplineSettingsResponse } from '../api/autopilotTypes'
import { DisciplineSettingsPage } from './DisciplineSettingsPage'

afterEach(() => vi.restoreAllMocks())

it.each([false, true])(
  'saves only the edited field after another limit changes (pending %s)',
  async (pending) => {
    const reset = new Date(Date.now() + 3600000).toISOString()
    const original: DisciplineSettingsResponse = {
      nextReset: reset,
      tightened: [],
      settings: [
        {
          key: 'riskPct',
          label: 'Risk per trade',
          value: '3',
          min: '0.1',
          max: '50',
          stricter: 'LOWER',
          pendingValue: null,
          pendingAppliesAt: null,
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
    }
    const refreshed = {
      ...original,
      settings: original.settings.map((row) =>
        row.key !== 'riskPct'
          ? row
          : pending
            ? { ...row, pendingValue: '5', pendingAppliesAt: reset }
            : { ...row, value: '1' },
      ),
    }
    const fetch = vi.spyOn(api, 'fetchDisciplineSettings').mockResolvedValue(original)
    vi.spyOn(api, 'fetchCalendarEvents').mockResolvedValue([])
    const save = vi.spyOn(api, 'updateDisciplineSettings').mockResolvedValue(refreshed)
    const client = new QueryClient({ defaultOptions: { queries: { retry: false } } })
    render(
      <QueryClientProvider client={client}>
        <MemoryRouter>
          <DisciplineSettingsPage />
        </MemoryRouter>
      </QueryClientProvider>,
    )
    const trades = await screen.findByLabelText(/Trades per day/)
    await userEvent.clear(trades)
    await userEvent.type(trades, '2')
    fetch.mockResolvedValue(refreshed)
    await act(() => client.invalidateQueries({ queryKey: ['discipline', 'settings'] }))
    await screen.findByText(/Your limits changed/)
    await userEvent.click(screen.getByRole('button', { name: 'Save' }))
    await waitFor(() => expect(save).toHaveBeenCalledTimes(1))
    expect(save.mock.calls[0][0]).toEqual({ maxTradesPerDay: 2 })
  },
)
