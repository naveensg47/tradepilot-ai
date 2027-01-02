import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { act, fireEvent, render, screen } from '@testing-library/react'
import { MemoryRouter } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import * as api from '../api/autopilotApi'
import type { AutopilotStatus, ExchangeAccount } from '../api/autopilotTypes'
import { LivePricesContext } from '../hooks/livePricesContext'
import type { LivePrices } from '../hooks/useLivePrices'
import { PanicPage } from './PanicPage'

const account: ExchangeAccount = {
  fetchedAt: '2026-12-14T10:00:00Z',
  testnet: true,
  asset: 'USD',
  balance: '1000',
  positions: [{ symbol: 'XAUTUSD', side: 'LONG', contracts: 3, entryPrice: '2650.5' }],
  orders: [
    {
      id: 1,
      symbol: 'XAUTUSD',
      side: 'SELL',
      kind: 'STOP_LOSS',
      contracts: 3,
      price: '2640',
      state: 'OPEN',
      fromApp: true,
    },
  ],
  error: null,
} as ExchangeAccount

const status = {
  mode: 'EXCHANGE',
  state: 'ACTIVE',
  reasons: [],
  meters: { pnlToday: 12.4 },
} as unknown as AutopilotStatus

const prices: LivePrices = {
  book: {
    XAUTUSD: {
      ticker: {
        symbol: 'XAUTUSD',
        lastPrice: '2655',
        markPrice: null,
        bestBid: null,
        bestAsk: null,
        volume24h: null,
        timestamp: null,
        stale: false,
      },
      direction: 'up',
      changeCount: 1,
      delayMs: null,
    },
  },
  status: undefined,
  connection: 'open',
  loadError: null,
}

/** Renders the page with a fresh query cache and fixed live prices. */
function renderPage() {
  render(
    <QueryClientProvider
      client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}
    >
      <LivePricesContext.Provider value={prices}>
        <MemoryRouter>
          <PanicPage />
        </MemoryRouter>
      </LivePricesContext.Provider>
    </QueryClientProvider>,
  )
}

describe('PanicPage', () => {
  beforeEach(() => {
    vi.useFakeTimers({
      toFake: [
        'setTimeout',
        'setInterval',
        'requestAnimationFrame',
        'cancelAnimationFrame',
        'performance',
      ],
    })
    vi.spyOn(api, 'fetchExchangeAccount').mockResolvedValue(account)
    vi.spyOn(api, 'fetchAutopilotStatus').mockResolvedValue(status)
  })

  afterEach(() => {
    vi.useRealTimers()
    vi.restoreAllMocks()
  })

  it('shows what is open before the button', async () => {
    renderPage()
    await act(async () => {
      await vi.advanceTimersByTimeAsync(10)
    })

    expect(screen.getByText('Close 1 trade, cancel 1 order and stop the autopilot?')).toBeTruthy()
    expect(screen.getByText('+4.5 pts')).toBeTruthy()
    expect(screen.getByText('+$12.40')).toBeTruthy()
    expect(document.head.querySelector('link[rel="manifest"]')?.getAttribute('href')).toBe(
      '/panic.webmanifest',
    )
  })

  it.each(['blur', 'window', 'visibility', 'escape'])(
    'cancels an interrupted keyboard hold on %s',
    async (reason) => {
      const kill = vi.spyOn(api, 'pressKillSwitch').mockRejectedValue(new Error('unexpected press'))
      renderPage()
      const button = screen.getByRole('button', { name: /hold for 2 seconds/i })
      button.focus()
      fireEvent.keyDown(button, { key: ' ' })
      await act(async () => {
        await vi.advanceTimersByTimeAsync(800)
      })
      expect(screen.getByText('Keep holding…')).toBeTruthy()
      if (reason === 'blur') fireEvent.blur(button)
      if (reason === 'window') fireEvent(window, new Event('blur'))
      if (reason === 'visibility') fireEvent(document, new Event('visibilitychange'))
      if (reason === 'escape') fireEvent.keyDown(button, { key: 'Escape' })
      await act(async () => {
        await vi.advanceTimersByTimeAsync(2100)
      })
      expect(kill).not.toHaveBeenCalled()
    },
  )

  it('does nothing on a short tap and closes everything after a 2-second hold', async () => {
    const kill = vi.spyOn(api, 'pressKillSwitch').mockResolvedValue({
      killedAt: '2026-12-14T10:00:05Z',
      closedPositions: ['XAUTUSD long 3 contracts'],
      cancelledOrders: ['XAUTUSD order 1'],
      failures: [],
      resumeInfo: 'Trading stays off.',
    })
    renderPage()
    const button = screen.getByRole('button', { name: /hold for 2 seconds/i })

    fireEvent.pointerDown(button, { button: 0 })
    await act(async () => {
      await vi.advanceTimersByTimeAsync(800)
    })
    fireEvent.pointerUp(button)
    await act(async () => {
      await vi.advanceTimersByTimeAsync(3000)
    })
    expect(kill).not.toHaveBeenCalled()

    fireEvent.pointerDown(button, { button: 0 })
    await act(async () => {
      await vi.advanceTimersByTimeAsync(2100)
    })

    expect(kill).toHaveBeenCalledTimes(1)
    expect(screen.getByText('Closed: XAUTUSD long 3 contracts.')).toBeTruthy()
  })

  it('shows unknown, not zero, when Delta cannot be read (U13)', async () => {
    vi.spyOn(api, 'fetchExchangeAccount').mockRejectedValue(new Error('503'))
    renderPage()
    await act(async () => {
      await vi.advanceTimersByTimeAsync(10)
    })

    expect(screen.getAllByText('Unknown')).toHaveLength(2)
    expect(screen.queryByText('0')).toBeNull()
    expect(screen.getByText(/Delta: unknown/)).toBeTruthy()
    expect(screen.getByText(/Exposure is unknown/)).toBeTruthy()
  })

  it('confirms nothing is open only from a fresh Delta read after the press', async () => {
    vi.spyOn(api, 'pressKillSwitch').mockResolvedValue({
      killedAt: '2026-12-14T10:00:05Z',
      closedPositions: ['XAUTUSD long 3 contracts'],
      cancelledOrders: ['XAUTUSD order 1'],
      failures: [],
      resumeInfo: 'Trading stays off.',
    })
    renderPage()
    await act(async () => {
      await vi.advanceTimersByTimeAsync(10)
    })
    vi.spyOn(api, 'fetchExchangeAccount').mockResolvedValue({
      ...account,
      fetchedAt: '2026-12-14T10:00:07Z',
      positions: [],
      orders: [],
    })
    const button = screen.getByRole('button', { name: /hold for 2 seconds/i })
    fireEvent.pointerDown(button, { button: 0 })
    await act(async () => {
      await vi.advanceTimersByTimeAsync(2100)
    })
    await act(async () => {
      await vi.advanceTimersByTimeAsync(50)
    })

    expect(
      screen.getByText('Confirmed: Delta shows no open trades and no waiting orders.'),
    ).toBeTruthy()
  })
})
