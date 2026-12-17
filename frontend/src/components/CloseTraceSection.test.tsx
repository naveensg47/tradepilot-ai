import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it, vi } from 'vitest'
import * as api from '../api/reportsApi'
import type { CloseTrace } from '../api/reportsTypes'
import { CloseTraceSection } from './CloseTraceSection'

const traces: CloseTrace[] = [
  {
    decisionId: 2,
    symbol: 'XAUTUSD',
    timeframe: '15m',
    closedAt: '2026-12-17T10:15:00Z',
    decidedAt: '2026-12-17T10:15:04Z',
    readSeconds: 4,
    aiLatencyMs: 2100,
    result: 'LOW_CONVICTION',
    detail: null,
    paths: [
      {
        kind: 'READ',
        ideaId: null,
        stage: 'PASSED',
        reason: 'LOW_CONVICTION',
        secondsFromClose: 4,
      },
      { kind: 'IDEA', ideaId: 7, stage: 'VETOED', reason: 'DAILY_LOSS', secondsFromClose: 400 },
      { kind: 'IDEA', ideaId: 8, stage: 'FILLED', reason: null, secondsFromClose: 65 },
    ],
  },
  {
    decisionId: 1,
    symbol: 'BTCUSD',
    timeframe: '15m',
    closedAt: '2026-12-17T10:00:00Z',
    decidedAt: '2026-12-17T10:00:02Z',
    readSeconds: 2,
    aiLatencyMs: null,
    result: 'NO_CODE_SETUP',
    detail: null,
    paths: [
      {
        kind: 'READ',
        ideaId: null,
        stage: 'NOT_READ',
        reason: 'NO_CODE_SETUP',
        secondsFromClose: 2,
      },
    ],
  },
]

/** Renders the section with a fresh query cache. */
function renderSection() {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  return render(
    <QueryClientProvider client={client}>
      <CloseTraceSection />
    </QueryClientProvider>,
  )
}

describe('CloseTraceSection', () => {
  afterEach(() => vi.restoreAllMocks())

  it('shows each close, every path it took, the reason and the time', async () => {
    const spy = vi.spyOn(api, 'fetchCloseTrace').mockResolvedValue(traces)
    renderSection()

    expect((await screen.findAllByText('Blocked by a safety rule')).length).toBe(2)
    expect(spy).toHaveBeenCalledWith(24, null)
    expect(screen.getByText('Daily loss')).toBeTruthy()
    expect(screen.getByText('+7 min')).toBeTruthy()
    expect(screen.getByText('+65 s')).toBeTruthy()
    expect(screen.getByText(/read 4 s after the close, AI 2 s/)).toBeTruthy()
    expect(screen.getByText('No setup on the chart, so the AI was not asked.')).toBeTruthy()
    const totals = screen.getByRole('list', { name: 'How they ended' })
    expect(within(totals).getByText('Not read')).toBeTruthy()
    expect(within(totals).getByText('Filled')).toBeTruthy()
  })

  it('asks again for the instrument and look back chosen', async () => {
    const spy = vi.spyOn(api, 'fetchCloseTrace').mockResolvedValue([])
    renderSection()
    expect(await screen.findByText('No candle closes in this time.')).toBeTruthy()

    await userEvent.click(screen.getByRole('button', { name: 'Gold' }))
    await userEvent.click(screen.getByRole('button', { name: '72 h' }))
    expect(spy).toHaveBeenLastCalledWith(72, 'XAUTUSD')
  })
})
