import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router'
import { afterEach, describe, expect, it, vi } from 'vitest'
import * as api from '../api/twoFactorApi'
import { SecuritySettingsPage } from './SecuritySettingsPage'

/** Renders the page with a fresh query cache. */
function renderPage() {
  render(
    <QueryClientProvider
      client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}
    >
      <MemoryRouter>
        <SecuritySettingsPage />
      </MemoryRouter>
    </QueryClientProvider>,
  )
}

describe('SecuritySettingsPage', () => {
  afterEach(() => vi.restoreAllMocks())

  it('explains the server key when it is not available', async () => {
    vi.spyOn(api, 'fetchTwoFactor').mockResolvedValue({
      available: false,
      enabled: false,
      recoveryCodesLeft: 0,
    })
    renderPage()

    expect(await screen.findByText(/TRADEPILOT_ENCRYPTION_KEY/)).toBeTruthy()
    expect(screen.queryByRole('button', { name: 'Set up two-step sign-in' })).toBeNull()
  })

  it('sets up with a QR code, then shows the recovery codes once', async () => {
    vi.spyOn(api, 'fetchTwoFactor').mockResolvedValue({
      available: true,
      enabled: false,
      recoveryCodesLeft: 0,
    })
    vi.spyOn(api, 'startTwoFactorSetup').mockResolvedValue({
      secret: 'JBSWY3DPEHPK3PXP',
      otpauthUri: 'otpauth://totp/TradePilot:a%40x.io?secret=JBSWY3DPEHPK3PXP&issuer=TradePilot',
    })
    const enable = vi.spyOn(api, 'enableTwoFactor').mockResolvedValue(['k7pm-x3dq', 'abcd-efgh'])
    renderPage()

    await userEvent.click(await screen.findByRole('button', { name: 'Set up two-step sign-in' }))
    expect(await screen.findByText('JBSW Y3DP EHPK 3PXP')).toBeTruthy()
    await userEvent.type(screen.getByLabelText(/Type the 6-digit code/), '123456')
    await userEvent.click(screen.getByRole('button', { name: 'Switch on' }))

    expect(enable).toHaveBeenCalledWith('123456')
    expect(await screen.findByText('k7pm-x3dq')).toBeTruthy()
    expect(screen.getByText(/shown only once/)).toBeTruthy()
  })

  it('switches off only with the password and a code', async () => {
    vi.spyOn(api, 'fetchTwoFactor').mockResolvedValue({
      available: true,
      enabled: true,
      recoveryCodesLeft: 2,
    })
    const disable = vi.spyOn(api, 'disableTwoFactor').mockResolvedValue()
    renderPage()

    expect(await screen.findByText(/2 recovery codes left/)).toBeTruthy()
    await userEvent.click(screen.getByRole('button', { name: 'Switch off…' }))
    await userEvent.type(screen.getByLabelText('Password'), 'correct horse battery')
    await userEvent.type(screen.getByLabelText(/Code from the app/), '654321')
    await userEvent.click(screen.getByRole('button', { name: 'Switch off' }))

    expect(disable).toHaveBeenCalledWith('correct horse battery', '654321')
  })
})
