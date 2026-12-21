import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { ApiError } from '../api/http'
import * as reports from '../api/reportsApi'
import * as api from '../api/venueApi'
import { DeltaAccountCard } from './DeltaAccountCard'

/** Renders the card with a fresh query cache. */
function renderCard() {
  render(
    <QueryClientProvider
      client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}
    >
      <MemoryRouter>
        <DeltaAccountCard />
      </MemoryRouter>
    </QueryClientProvider>,
  )
}

const ON_TESTNET: api.VenueInfo = {
  venue: 'TESTNET',
  testnet: true,
  testnetKey: true,
  liveKey: true,
  liveAllowed: true,
  openTrades: 0,
  blocker: null,
  balance: null,
}

describe('DeltaAccountCard', () => {
  afterEach(() => vi.restoreAllMocks())

  it('asks for the password before real money and shows the go-live check', async () => {
    vi.spyOn(api, 'fetchVenue').mockResolvedValue(ON_TESTNET)
    vi.spyOn(reports, 'fetchGoLive').mockResolvedValue({
      ready: false,
      tradingSince: null,
      checks: [{ key: 'SAMPLE', title: 'At least 50 trades', result: 'NOT_YET', detail: '' }],
    })
    const switchVenue = vi.spyOn(api, 'switchVenue').mockResolvedValue({
      ...ON_TESTNET,
      venue: 'LIVE',
      testnet: false,
      balance: '250.5',
    })
    const user = userEvent.setup()
    renderCard()

    await user.click(await screen.findByRole('radio', { name: /My real Delta account/ }))
    expect(await screen.findByText('At least 50 trades')).toBeTruthy()
    const go = screen.getByRole('button', { name: 'Use my real account' })
    expect(go).toBeDisabled()
    await user.click(screen.getByLabelText(/I understand/))
    await user.type(screen.getByLabelText(/TradePilot password/), 'pw-1')
    await user.click(go)

    expect(switchVenue).toHaveBeenCalledWith('LIVE', 'pw-1')
    expect(await screen.findByText(/Balance: \$250\.5/)).toBeTruthy()
  })

  it('shows a wrong password and stays on the testnet', async () => {
    vi.spyOn(api, 'fetchVenue').mockResolvedValue(ON_TESTNET)
    vi.spyOn(reports, 'fetchGoLive').mockResolvedValue({
      ready: true,
      tradingSince: null,
      checks: [],
    })
    vi.spyOn(api, 'switchVenue').mockRejectedValue(
      new ApiError(400, 'Bad Request', 'Wrong password.'),
    )
    const user = userEvent.setup()
    renderCard()

    await user.click(await screen.findByRole('radio', { name: /My real Delta account/ }))
    await user.click(screen.getByLabelText(/I understand/))
    await user.type(screen.getByLabelText(/TradePilot password/), 'nope')
    await user.click(screen.getByRole('button', { name: 'Use my real account' }))

    expect(await screen.findByText('Wrong password.')).toBeTruthy()
    expect(screen.getByRole('radio', { name: /Delta testnet/ })).toHaveAttribute(
      'aria-checked',
      'true',
    )
  })

  it('switches back to the testnet in one click', async () => {
    vi.spyOn(api, 'fetchVenue').mockResolvedValue({ ...ON_TESTNET, venue: 'LIVE', testnet: false })
    const switchVenue = vi.spyOn(api, 'switchVenue').mockResolvedValue(ON_TESTNET)
    const user = userEvent.setup()
    renderCard()

    await user.click(await screen.findByRole('radio', { name: /Delta testnet/ }))

    expect(switchVenue).toHaveBeenCalledWith('TESTNET', undefined)
  })

  it('explains why the other account cannot be chosen', async () => {
    vi.spyOn(api, 'fetchVenue').mockResolvedValue({
      ...ON_TESTNET,
      openTrades: 1,
      blocker: '1 autopilot trade is still open.',
    })
    renderCard()

    expect(await screen.findByText('1 autopilot trade is still open.')).toBeTruthy()
    expect(screen.getByRole('radio', { name: /My real Delta account/ })).toBeDisabled()
  })
})
