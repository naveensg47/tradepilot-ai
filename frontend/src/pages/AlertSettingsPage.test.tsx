import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router'
import { afterEach, describe, expect, it, vi } from 'vitest'
import * as api from '../api/alertsApi'
import type { AlertSettings } from '../api/alertsTypes'
import { ApiError } from '../api/http'
import { AlertSettingsPage } from './AlertSettingsPage'

const settings: AlertSettings = {
  enabled: true,
  configured: true,
  alerts: [
    {
      key: 'tradeOpened',
      label: 'Trade opened',
      description: 'When an entry fills.',
      enabled: true,
    },
    {
      key: 'readyArmed',
      label: 'Ready trade waiting',
      description: 'Several an hour.',
      enabled: false,
    },
  ],
}

/** Renders the page with a fresh query cache. */
function renderPage(path = '/settings/alerts') {
  render(
    <QueryClientProvider
      client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}
    >
      <MemoryRouter initialEntries={[path]}>
        <AlertSettingsPage />
      </MemoryRouter>
    </QueryClientProvider>,
  )
}

describe('AlertSettingsPage', () => {
  afterEach(() => vi.restoreAllMocks())

  it('lists only the alerts of the open broker account', async () => {
    const index = { ...settings.alerts[0], key: 'indexSuggestion', label: 'Nifty and Sensex' }
    vi.spyOn(api, 'fetchAlertSettings').mockResolvedValue({
      ...settings,
      alerts: [...settings.alerts, index],
    })
    renderPage('/zerodha/settings/alerts')
    expect(await screen.findByRole('switch', { name: 'Nifty and Sensex' })).toBeInTheDocument()
    expect(screen.getAllByRole('switch')).toHaveLength(1)
    expect(screen.queryByText('Act from your phone')).not.toBeInTheDocument()
  })

  it('shows a switch per alert and saves a change', async () => {
    vi.spyOn(api, 'fetchAlertSettings').mockResolvedValue(settings)
    const update = vi.spyOn(api, 'updateAlertSettings').mockResolvedValue({
      ...settings,
      alerts: settings.alerts.map((a) => ({ ...a, enabled: true })),
    })
    renderPage()
    const ready = await screen.findByRole('switch', { name: 'Ready trade waiting' })
    expect(ready).toHaveAttribute('aria-checked', 'false')
    await userEvent.click(ready)
    expect(update).toHaveBeenCalledWith({ readyArmed: true })
    expect(await screen.findByRole('switch', { name: 'Ready trade waiting' })).toHaveAttribute(
      'aria-checked',
      'true',
    )
  })

  it('sends a test message and shows Telegram’s reason when it fails', async () => {
    vi.spyOn(api, 'fetchAlertSettings').mockResolvedValue(settings)
    vi.spyOn(api, 'sendTestAlert').mockRejectedValue(
      new ApiError(502, 'Bad Gateway', 'Telegram answered HTTP 400: Bad Request: chat not found'),
    )
    renderPage()
    await userEvent.click(await screen.findByRole('button', { name: 'Send test message' }))
    expect(await screen.findByRole('alert')).toHaveTextContent('chat not found')
  })

  it('explains the set-up when Telegram is not configured', async () => {
    vi.spyOn(api, 'fetchAlertSettings').mockResolvedValue({ ...settings, configured: false })
    renderPage()
    expect(await screen.findByText('Telegram is not set up yet')).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Send test message' })).not.toBeInTheDocument()
  })

  it('is read-only for an account whose phone does not get the alerts (R13)', async () => {
    vi.spyOn(api, 'fetchAlertSettings').mockResolvedValue({
      ...settings,
      canChange: false,
      setup: { botTokenSet: true, chatIdSet: true, commandsOn: true },
    })
    const update = vi.spyOn(api, 'updateAlertSettings')
    renderPage()
    expect(await screen.findByRole('note')).toHaveTextContent('only that account can change them')
    expect(screen.getByRole('switch', { name: 'Ready trade waiting' })).toBeDisabled()
    expect(screen.getByRole('button', { name: 'Send test message' })).toBeDisabled()
    expect(update).not.toHaveBeenCalled()
  })

  it('says which Telegram setting is missing, never its value (R13)', async () => {
    vi.spyOn(api, 'fetchAlertSettings').mockResolvedValue({
      ...settings,
      configured: false,
      canChange: true,
      setup: { botTokenSet: true, chatIdSet: false, commandsOn: false },
    })
    renderPage()
    expect(await screen.findByText(/Bot token \(TELEGRAM_BOT_TOKEN\): set/)).toBeTruthy()
    expect(screen.getByText(/Chat id \(TELEGRAM_CHAT_ID\): missing/)).toBeTruthy()
  })
})
