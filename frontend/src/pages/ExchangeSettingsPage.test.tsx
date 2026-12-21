import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen, within } from '@testing-library/react'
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

/** Serves the testnet card; the real-account card stays loading unless a test sets it. */
function serveTestnet(status: api.ExchangeKeyStatus) {
  return vi
    .spyOn(api, 'fetchExchangeKey')
    .mockImplementation((venue) =>
      venue === 'LIVE' ? new Promise(() => {}) : Promise.resolve(status),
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
    serveTestnet({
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
    serveTestnet(NOTHING_SAVED)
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

    expect(save).toHaveBeenCalledWith('abcdwxyz', 'secret123', 'TESTNET')
    expect(await screen.findByText(/Delta accepted the key/)).toBeTruthy()
    expect(screen.getByText('…wxyz')).toBeTruthy()
    expect((screen.getByLabelText('API secret') as HTMLInputElement).value).toBe('')
  })

  it('shows why Delta refused a key', async () => {
    serveTestnet(NOTHING_SAVED)
    vi.spyOn(api, 'saveExchangeKey').mockRejectedValue(
      new ApiError(400, 'Bad Request', 'Delta refused this key. Check you copied both parts.'),
    )
    renderPage()

    await userEvent.type(await screen.findByLabelText('API key'), 'typo1234')
    await userEvent.type(screen.getByLabelText('API secret'), 'secret123')
    await userEvent.click(screen.getByRole('button', { name: 'Save and check' }))

    // U12: a refused key is called a key problem, never a connection problem.
    expect(await screen.findByRole('alert')).toHaveProperty(
      'textContent',
      'Problem with the keyDelta refused this key. Check you copied both parts.',
    )
  })

  it('removes the saved key after confirming', async () => {
    serveTestnet({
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

    expect(remove).toHaveBeenCalledWith('TESTNET')
    expect(await screen.findByText(/key from the server’s .env/)).toBeTruthy()
    expect(screen.queryByText('…wxyz')).toBeNull()
  })

  it('keeps a separate key for the real account', async () => {
    vi.spyOn(api, 'fetchExchangeKey').mockImplementation((venue) =>
      Promise.resolve(
        venue === 'LIVE'
          ? { ...NOTHING_SAVED, venue: 'LIVE', source: 'NONE' }
          : {
              ...NOTHING_SAVED,
              venue: 'TESTNET',
              saved: true,
              keyHint: 'demo',
              source: 'SETTINGS',
            },
      ),
    )
    const save = vi.spyOn(api, 'saveExchangeKey').mockResolvedValue({
      status: { ...NOTHING_SAVED, venue: 'LIVE', saved: true, keyHint: 'real', source: 'SETTINGS' },
      check: 'ACCEPTED',
      message: 'Delta accepted the real account key.',
    })
    renderPage()

    const live = await screen.findByRole('region', { name: /Real Delta account key/ })
    expect(within(live).getByText(/trades real money/)).toBeTruthy()
    await userEvent.type(within(live).getByLabelText('API key'), 'liveabcdreal')
    await userEvent.type(within(live).getByLabelText('API secret'), 'secret123')
    await userEvent.click(within(live).getByRole('button', { name: 'Save and check' }))

    expect(save).toHaveBeenCalledWith('liveabcdreal', 'secret123', 'LIVE')
    expect(await within(live).findByText('…real')).toBeTruthy()
    const testnet = screen.getByRole('region', { name: /Delta testnet key/ })
    expect(within(testnet).getByText('…demo')).toBeTruthy()
  })
})
