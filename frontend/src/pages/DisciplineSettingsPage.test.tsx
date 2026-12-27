import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { act, render, screen, waitFor } from '@testing-library/react'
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

/** Renders the page with a fresh query cache, and returns the cache so a test can refetch. */
function renderPage(): QueryClient {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  render(
    <QueryClientProvider client={client}>
      <MemoryRouter>
        <DisciplineSettingsPage />
      </MemoryRouter>
    </QueryClientProvider>,
  )
  return client
}

/** The same limits after another screen made trades per day stricter (4 to 2). */
const changedElsewhere: DisciplineSettingsResponse = {
  ...settings,
  settings: settings.settings.map((r) => (r.key === 'maxTradesPerDay' ? { ...r, value: '2' } : r)),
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

  it('says how a change compares with the value in force', async () => {
    vi.spyOn(api, 'fetchDisciplineSettings').mockResolvedValue(settings)
    vi.spyOn(api, 'fetchCalendarEvents').mockResolvedValue([])
    renderPage()

    const trades = await screen.findByLabelText(/Trades per day/)
    await userEvent.clear(trades)
    await userEvent.type(trades, '6')
    expect(screen.getByText('Looser than 4: applies at midnight')).toBeTruthy()
    await userEvent.clear(trades)
    await userEvent.type(trades, '3')
    expect(screen.getByText('Stricter than 4: applies now')).toBeTruthy()
  })
})

describe('DisciplineSettingsPage when limits change elsewhere (U10)', () => {
  afterEach(() => vi.restoreAllMocks())

  it('an untouched form quietly takes the new values', async () => {
    const fetch = vi.spyOn(api, 'fetchDisciplineSettings').mockResolvedValue(settings)
    vi.spyOn(api, 'fetchCalendarEvents').mockResolvedValue([])
    const client = renderPage()
    expect(await screen.findByLabelText(/Trades per day/)).toHaveProperty('value', '4')

    fetch.mockResolvedValue(changedElsewhere)
    await act(() => client.invalidateQueries({ queryKey: ['discipline', 'settings'] }))

    await waitFor(() =>
      expect(screen.getByLabelText(/Trades per day/)).toHaveProperty('value', '2'),
    )
    expect(screen.queryByRole('alert')).toBeNull()
  })

  it('keeps typed edits, says the limits changed, and can start again', async () => {
    const fetch = vi.spyOn(api, 'fetchDisciplineSettings').mockResolvedValue(settings)
    vi.spyOn(api, 'fetchCalendarEvents').mockResolvedValue([])
    const client = renderPage()
    const trades = await screen.findByLabelText(/Trades per day/)
    await userEvent.clear(trades)
    await userEvent.type(trades, '3')

    fetch.mockResolvedValue(changedElsewhere)
    await act(() => client.invalidateQueries({ queryKey: ['discipline', 'settings'] }))

    expect(await screen.findByText(/Your limits changed while this page was open/)).toBeTruthy()
    expect(screen.getByLabelText(/Trades per day/)).toHaveProperty('value', '3')
    // Checked against the new value in force (2), 3 is now looser.
    expect(screen.getByText('Looser than 2: applies at midnight')).toBeTruthy()

    await userEvent.click(screen.getByRole('button', { name: 'Start again from the new values' }))
    expect(screen.getByLabelText(/Trades per day/)).toHaveProperty('value', '2')
    expect(screen.queryByText(/Your limits changed/)).toBeNull()
  })

  it('does not call its own save a change from elsewhere', async () => {
    vi.spyOn(api, 'fetchDisciplineSettings').mockResolvedValue(settings)
    vi.spyOn(api, 'fetchCalendarEvents').mockResolvedValue([])
    vi.spyOn(api, 'updateDisciplineSettings').mockResolvedValue({
      ...changedElsewhere,
      tightened: ['maxTradesPerDay'],
    })
    renderPage()
    const trades = await screen.findByLabelText(/Trades per day/)
    await userEvent.clear(trades)
    await userEvent.type(trades, '2')
    await userEvent.click(screen.getByRole('button', { name: 'Save' }))

    expect(await screen.findByText(/^Stricter limits are in force now./)).toBeTruthy()
    expect(screen.getByLabelText(/Trades per day/)).toHaveProperty('value', '2')
    expect(screen.queryByText(/Your limits changed/)).toBeNull()
  })
})

describe('DisciplineSettingsPage standard values (ADR-0163)', () => {
  afterEach(() => vi.restoreAllMocks())

  it('shows the standard, marks what is much looser and still lets it be saved', async () => {
    const loose: DisciplineSettingsResponse = {
      ...settings,
      settings: [
        {
          ...settings.settings[0],
          key: 'dailyLossPct',
          label: 'Daily loss limit (% of balance)',
          value: '40',
          pendingValue: null,
          standard: '3',
        },
        { ...settings.settings[1], standard: '4' },
      ],
    }
    vi.spyOn(api, 'fetchDisciplineSettings').mockResolvedValue(loose)
    vi.spyOn(api, 'fetchCalendarEvents').mockResolvedValue([])
    const save = vi.spyOn(api, 'updateDisciplineSettings').mockResolvedValue(loose)
    renderPage()

    const note = await screen.findByRole('status', { name: 'Loose limits' })
    expect(note.textContent).toContain('1 limit is much looser than standard')
    expect(note.textContent).toContain('after losing 40% of the balance')
    expect(screen.getByText('Standard 4 · you can set 1 to 50')).toBeTruthy()
    expect(screen.getAllByText('Much looser than standard')).toHaveLength(1)

    const trades = screen.getByLabelText(/Trades per day/)
    await userEvent.clear(trades)
    await userEvent.type(trades, '50')
    expect(screen.getAllByText('Much looser than standard')).toHaveLength(2)
    await userEvent.click(screen.getByRole('button', { name: 'Save' }))
    expect(save.mock.calls[0][0]).toEqual({ maxTradesPerDay: 50 })
  })
})
