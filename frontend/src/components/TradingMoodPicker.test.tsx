import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import * as api from '../api/moodApi'
import type { TradingMoods } from '../api/moodTypes'
import { TradingMoodPicker } from './TradingMoodPicker'

/** A 30% limit, of which a trade really uses 3%; Bold changes the limit but not the trade. */
const own: TradingMoods = {
  current: null,
  waiting: false,
  risk: { limit: '30', bestSetup: '3', otherSetups: '1.5' },
  moods: [
    {
      key: 'CALM',
      title: 'Calm',
      line: 'Small trades.',
      risk: { limit: '1', bestSetup: '1', otherSetups: '0.5' },
      changes: [
        { key: 'riskPct', from: '30', to: '1', effect: 'NOW' },
        { key: 'goodDayStop', from: '0', to: '1', effect: 'NOW' },
      ],
    },
    {
      key: 'BOLD',
      title: 'Bold',
      line: 'Full-size trades.',
      risk: { limit: '3', bestSetup: '3', otherSetups: '1.5' },
      changes: [
        { key: 'riskPct', from: '30', to: '3', effect: 'NOW' },
        { key: 'maxTradesPerDay', from: '4', to: '10', effect: 'AT_RESET' },
      ],
    },
  ],
  nextReset: '2026-12-25T18:30:00Z',
}

/** The same account after picking Bold, with the looser part still waiting. */
const bold: TradingMoods = {
  ...own,
  current: 'BOLD',
  waiting: true,
  moods: own.moods.map((m) => (m.key === 'BOLD' ? { ...m, changes: [] } : m)),
}

/** Renders the picker with a fresh query cache. */
function renderPicker() {
  render(
    <QueryClientProvider
      client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}
    >
      <TradingMoodPicker />
    </QueryClientProvider>,
  )
}

describe('TradingMoodPicker (ADR-0132)', () => {
  beforeEach(() => {
    vi.spyOn(api, 'fetchTradingMoods').mockResolvedValue(own)
  })
  afterEach(() => vi.restoreAllMocks())

  it('shows what a trade really risks, not the limit', async () => {
    renderPicker()

    expect(await screen.findByText('Your own mix')).toBeTruthy()
    expect(screen.getAllByText(/Risks up to 3% per trade, 1.5% on weaker setups/).length).toBe(2)
  })

  it('previews before it saves, and can be left without a change', async () => {
    const pick = vi.spyOn(api, 'pickTradingMood').mockResolvedValue(bold)
    renderPicker()

    await userEvent.click(await screen.findByRole('button', { name: 'See what Bold changes' }))
    const preview = screen.getByRole('region', { name: 'What Bold changes' })
    expect(within(preview).getByText('3%, no change')).toBeTruthy()
    expect(within(preview).getByText(/Your limit goes from 30% to 3%/)).toBeTruthy()
    expect(within(preview).getByText('From midnight')).toBeTruthy()

    await userEvent.click(screen.getByRole('button', { name: 'Keep my settings' }))
    expect(screen.queryByRole('region', { name: 'What Bold changes' })).toBeNull()
    expect(pick).not.toHaveBeenCalled()
  })

  it('saves the mood only on "Use", then shows it as picked', async () => {
    const pick = vi.spyOn(api, 'pickTradingMood').mockResolvedValue(bold)
    renderPicker()

    await userEvent.click(await screen.findByRole('button', { name: 'See what Bold changes' }))
    await userEvent.click(screen.getByRole('button', { name: 'Use Bold' }))

    await waitFor(() => expect(screen.getByText('Bold, in full from midnight')).toBeTruthy())
    expect(pick.mock.calls[0][0]).toBe('BOLD')
    expect(screen.getByRole('button', { name: 'Bold, picked' })).toHaveProperty('disabled', true)
  })

  it('says nothing changed when saving fails', async () => {
    vi.spyOn(api, 'pickTradingMood').mockRejectedValue(new Error('offline'))
    renderPicker()

    await userEvent.click(await screen.findByRole('button', { name: 'See what Calm changes' }))
    await userEvent.click(screen.getByRole('button', { name: 'Use Calm' }))

    expect((await screen.findByRole('alert')).textContent).toContain('Nothing was changed')
    expect(screen.getByText('Your own mix')).toBeTruthy()
  })
})
