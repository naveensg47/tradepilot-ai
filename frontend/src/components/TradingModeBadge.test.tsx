import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen } from '@testing-library/react'
import { MemoryRouter } from 'react-router'
import { afterEach, describe, expect, it, vi } from 'vitest'
import * as api from '../api/autopilotApi'
import { TradingModeBadge } from './TradingModeBadge'

/** Renders the badge with a fresh cache and no retries. */
function renderBadge() {
  render(
    <QueryClientProvider
      client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}
    >
      <MemoryRouter>
        <TradingModeBadge />
      </MemoryRouter>
    </QueryClientProvider>,
  )
}

describe('TradingModeBadge', () => {
  afterEach(() => vi.restoreAllMocks())

  it('shows real money plainly when orders are not on the testnet', async () => {
    vi.spyOn(api, 'fetchTradingMode').mockResolvedValue({
      mode: 'EXCHANGE',
      exchangeAvailable: true,
      blocker: null,
      testnet: false,
      exchange: 'Delta',
    })
    renderBadge()
    expect(await screen.findByText('REAL MONEY')).toBeInTheDocument()
  })

  it('says the mode is unknown rather than guessing', async () => {
    vi.spyOn(api, 'fetchTradingMode').mockRejectedValue(new Error('down'))
    renderBadge()
    expect(await screen.findByText('Mode unknown')).toBeInTheDocument()
  })
})
