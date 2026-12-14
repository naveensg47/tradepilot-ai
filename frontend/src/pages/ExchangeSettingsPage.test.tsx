import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router'
import { afterEach, describe, expect, it, vi } from 'vitest'
import * as api from '../api/exchangeKeyApi'
import { ApiError } from '../api/http'
import { ExchangeSettingsPage } from './ExchangeSettingsPage'

/** Renders the page with a fresh query cache. */
function renderPage() {
  render(
    <QueryClientProvider
      client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}
    >
      <MemoryRouter>
        <ExchangeSettingsPage />
      </MemoryRouter>
    </QueryClientProvider>,
  )
}

const NOTHING_SAVED: api.ExchangeKeyStatus = {
  available: true,
  saved: false,
  keyHint: null,
  savedAt: null,
  source: 'ENV',
}

describe('ExchangeSettingsPage', () => {
  afterEach(() => vi.restoreAllMocks())

  it('explains the server key when saving is not available', async () => {
    vi.spyOn(api, 'fetchExchangeKey').mockResolvedValue({
      ...NOTHING_SAVED,
      available: false,
      source: 'NONE',
    })
    renderPage()

    expect(await screen.findByText(/TRADEPILOT_ENCRYPTION_KEY/)).toBeTruthy()
    expect(screen.getByText(/cannot place trades/)).toBeTruthy()
    expect(screen.queryByRole('button', { name: 'Save and check' })).toBeNull()
  })

  it('saves, shows Delta accepted it, and only the last four characters', async () => {
    vi.spyOn(api, 'fetchExchangeKey').mockResolvedValue(NOTHING_SAVED)
    const save = vi.spyOn(api, 'saveExchangeKey').mockResolvedValue({
      status: { ...NOTHING_SAVED, saved: true, keyHint: 'wxyz', source: 'SETTINGS' },
      check: 'ACCEPTED',
      message: 'Delta accepted the key. The autopilot uses it from now on.',
    })
    renderPage()

    expect(await screen.findByText(/key from the server’s .env/)).toBeTruthy()
    await userEvent.type(screen.getByLabelText('API key'), 'abcdwxyz')
    await userEvent.type(screen.getByLabelText('API secret'), 'secret123')
    await userEvent.click(screen.getByRole('button', { name: 'Save and check' }))

    expect(save).toHaveBeenCalledWith('abcdwxyz', 'secret123')
    expect(await screen.findByText(/Delta accepted the key/)).toBeTruthy()
    expect(screen.getByText('…wxyz')).toBeTruthy()
    expect((screen.getByLabelText('API secret') as HTMLInputElement).value).toBe('')
  })

  it('shows why Delta refused a key', async () => {
    vi.spyOn(api, 'fetchExchangeKey').mockResolvedValue(NOTHING_SAVED)
    vi.spyOn(api, 'saveExchangeKey').mockRejectedValue(
      new ApiError(400, 'Bad Request', 'Delta refused this key. Check you copied both parts.'),
    )
    renderPage()

    await userEvent.type(await screen.findByLabelText('API key'), 'typo1234')
    await userEvent.type(screen.getByLabelText('API secret'), 'secret123')
    await userEvent.click(screen.getByRole('button', { name: 'Save and check' }))

    expect(await screen.findByRole('alert')).toHaveProperty(
      'textContent',
      'Delta refused this key. Check you copied both parts.',
    )
  })

  it('removes the saved key after confirming', async () => {
    vi.spyOn(api, 'fetchExchangeKey').mockResolvedValue({
      ...NOTHING_SAVED,
      saved: true,
      keyHint: 'wxyz',
      savedAt: '2026-12-14T08:00:00Z',
      source: 'SETTINGS',
    })
    const remove = vi.spyOn(api, 'removeExchangeKey').mockResolvedValue(NOTHING_SAVED)
    renderPage()

    await userEvent.click(await screen.findByRole('button', { name: 'Remove saved key' }))
    await userEvent.click(screen.getByRole('button', { name: 'Yes, remove' }))

    expect(remove).toHaveBeenCalled()
    expect(await screen.findByText(/key from the server’s .env/)).toBeTruthy()
    expect(screen.queryByText('…wxyz')).toBeNull()
  })
})
