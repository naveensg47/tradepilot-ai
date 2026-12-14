import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router'
import { afterEach, describe, expect, it, vi } from 'vitest'
import * as api from '../api/sleepApi'
import type { SleepMode } from '../api/sleepTypes'
import { SleepSettingsPage } from './SleepSettingsPage'

const awake: SleepMode = {
  asleep: false,
  until: null,
  scheduleEnabled: false,
  start: '23:30:00',
  end: '07:00:00',
  zone: 'Asia/Kolkata',
  awayUntil: null,
  nextStart: null,
  whileAsleep: ['Risk per trade is halved.', 'At most one trade open at a time.'],
}

/** Renders the page with a fresh query cache. */
function renderPage() {
  render(
    <QueryClientProvider
      client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}
    >
      <MemoryRouter>
        <SleepSettingsPage />
      </MemoryRouter>
    </QueryClientProvider>,
  )
}

describe('SleepSettingsPage', () => {
  afterEach(() => vi.restoreAllMocks())

  it('saves the nightly schedule', async () => {
    vi.spyOn(api, 'fetchSleepMode').mockResolvedValue(awake)
    const save = vi
      .spyOn(api, 'saveSleepSchedule')
      .mockResolvedValue({ ...awake, scheduleEnabled: true })
    renderPage()

    await userEvent.click(await screen.findByLabelText('Use sleep mode every day'))
    await userEvent.click(screen.getByRole('button', { name: 'Save' }))

    expect(save).toHaveBeenCalledWith({ enabled: true, start: '23:30', end: '07:00' })
  })

  it('asks before starting an away time, because it cannot be ended early', async () => {
    vi.spyOn(api, 'fetchSleepMode').mockResolvedValue(awake)
    const setAway = vi
      .spyOn(api, 'setAwayUntil')
      .mockResolvedValue({ ...awake, asleep: true, until: '2026-12-15T01:30:00Z' })
    renderPage()

    await userEvent.click(await screen.findByRole('button', { name: 'Away for 2 hours' }))
    expect(setAway).not.toHaveBeenCalled()
    expect(screen.getByText(/cannot be ended early/)).toBeTruthy()

    await userEvent.click(screen.getByRole('button', { name: 'Start sleep mode' }))

    expect(setAway).toHaveBeenCalledTimes(1)
    expect(await screen.findByText(/Asleep until/)).toBeTruthy()
  })
})
