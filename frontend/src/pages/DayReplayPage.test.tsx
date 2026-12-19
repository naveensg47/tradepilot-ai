import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { fireEvent, render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import * as learning from '../api/learningApi'
import * as api from '../api/reportsApi'
import { at, sampleDay } from '../lib/dayReplay.fixture'
import { DayReplayPage } from './DayReplayPage'

// The chart draws on a canvas, which jsdom lacks; the frame maths is tested in dayReplay.test.ts.
vi.mock('../components/CandleChart', () => ({
  CandleChart: ({ title, bars }: { title: string; bars: unknown[] }) => (
    <div data-testid="candle-chart">
      {title} · {bars.length} candles
    </div>
  ),
}))

function renderPage() {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  return render(
    <QueryClientProvider client={client}>
      <MemoryRouter>
        <DayReplayPage />
      </MemoryRouter>
    </QueryClientProvider>,
  )
}

describe('DayReplayPage', () => {
  beforeEach(() => {
    vi.spyOn(api, 'fetchDayReplayCompare').mockResolvedValue([])
    vi.spyOn(learning, 'fetchProposals').mockResolvedValue([])
  })
  afterEach(() => vi.restoreAllMocks())

  it('loads a day and steps through its moments', async () => {
    const fetch = vi.spyOn(api, 'fetchDayReplay').mockResolvedValue(sampleDay())
    const user = userEvent.setup()
    renderPage()

    await user.click(screen.getByRole('button', { name: 'Load day' }))

    expect(await screen.findByTestId('candle-chart')).toHaveTextContent('2026-12-14 · 10 candles')
    expect(fetch).toHaveBeenCalledWith('XAUTUSD', expect.stringMatching(/^\d{4}-\d{2}-\d{2}$/))
    expect(screen.getByText('Buy took profit at 2662: +$24.00.')).toBeInTheDocument()
    expect(screen.getByText(/If left to run: would have won/)).toBeInTheDocument()

    await user.click(screen.getByRole('button', { name: /Next moment/ }))

    expect(screen.getByTestId('candle-chart')).toHaveTextContent('70 candles')
    expect(screen.getByLabelText('Replay time')).toHaveTextContent('01:10 IST')
  })

  it('reveals shadow evidence only once observed and hides it on rewind', async () => {
    const day = sampleDay()
    const view = day.plans[0]
    view.plan.status = 'EXPIRED'
    view.plan.closedAt = at(90)
    view.shadow = { state: 'RETEST', observedAt: at(92), close: 2651 }
    vi.spyOn(api, 'fetchDayReplay').mockResolvedValue(day)
    const user = userEvent.setup()
    renderPage()
    await user.click(screen.getByRole('button', { name: 'Load day' }))
    const slider = await screen.findByRole('slider')
    expect(screen.queryByText(/Trigger retested/)).toBeNull()
    slider.focus()
    fireEvent.change(slider, { target: { value: Date.parse(at(92)) / 1000 } })
    expect(screen.getByText(/Trigger retested/)).toBeInTheDocument()
    fireEvent.change(slider, { target: { value: Date.parse(at(91)) / 1000 } })
    expect(screen.queryByText(/Trigger retested/)).toBeNull()
  })
  it('filters the review tape and jumps between arming and closure', async () => {
    vi.spyOn(api, 'fetchDayReplay').mockResolvedValue(sampleDay())
    const user = userEvent.setup()
    renderPage()
    await user.click(screen.getByRole('button', { name: 'Load day' }))
    await user.click(await screen.findByRole('button', { name: 'Replaced' }))
    expect(screen.getByText('No matching plans.')).toBeInTheDocument()
    await user.click(screen.getByRole('button', { name: 'Fired' }))
    await user.click(screen.getByRole('button', { name: 'Jump to plan 7 Ended' }))
    expect(screen.getByLabelText('Replay time')).toHaveTextContent('01:30 IST')
    await user.click(screen.getByRole('button', { name: 'Jump to plan 7 Armed' }))
    expect(screen.getByLabelText('Replay time')).toHaveTextContent('01:10 IST')
  })
  it('explains a day that cannot be replayed', async () => {
    vi.spyOn(api, 'fetchDayReplay').mockRejectedValue(new Error('That day has not happened yet.'))
    const user = userEvent.setup()
    renderPage()

    await user.click(screen.getByRole('button', { name: 'Load day' }))

    expect(await screen.findByText('That day has not happened yet.')).toBeInTheDocument()
  })

  it('shows the real trade next to leaving the plan alone', async () => {
    vi.spyOn(api, 'fetchDayReplay').mockResolvedValue(sampleDay())
    vi.spyOn(api, 'fetchDayReplayCompare').mockResolvedValue([
      {
        planId: 7,
        direction: 'LONG',
        planStatus: 'FIRED',
        hypothetical: 'WIN',
        hypotheticalR: 1.4,
        tradeId: 3,
        tradeStatus: 'CLOSED',
        actualR: 1.45,
        actualPnl: '24',
      },
    ])
    const user = userEvent.setup()
    renderPage()

    await user.click(screen.getByRole('button', { name: 'Load day' }))

    const table = await screen.findByRole('region', { name: 'Actual vs if left to run' })
    expect(within(table).getByText('Traded: +1.45 R')).toBeInTheDocument()
    expect(within(table).getByText('would have won (+1.40 R)')).toBeInTheDocument()
    expect(within(table).getByText('+0.05 R')).toBeInTheDocument()
  })

  it('freezes the day at the replay moment with no hindsight', async () => {
    const full = sampleDay()
    const cut = {
      ...sampleDay(),
      plans: [],
      trades: [],
      candles: full.candles.slice(0, 5),
      note: 'As of 00:06',
    }
    const fetch = vi
      .spyOn(api, 'fetchDayReplay')
      .mockImplementation((_s, _d, asOf) => Promise.resolve(asOf ? cut : full))
    const user = userEvent.setup()
    renderPage()

    await user.click(screen.getByRole('button', { name: 'Load day' }))
    await user.click(await screen.findByRole('button', { name: /^Freeze at/ }))

    expect(fetch).toHaveBeenLastCalledWith(
      'XAUTUSD',
      '2026-12-14',
      expect.stringMatching(/:00\.000Z$/),
    )
    const panel = screen.getByRole('region', { name: 'Known at this moment' })
    expect(
      await within(panel).findByText(/As of 00:06: later prices, plans and results are hidden/),
    ).toBeInTheDocument()
    expect(within(panel).getByText('The AI had drawn no plan yet.')).toBeInTheDocument()
    expect(within(panel).queryByText(/If left to run/)).not.toBeInTheDocument()
  })

  it('saves an idea with the replay attached and records a decision', async () => {
    vi.spyOn(api, 'fetchDayReplay').mockResolvedValue(sampleDay())
    const saved = {
      id: 1,
      key: 'k-1',
      version: 1,
      title: 'Wait for the retest',
      change: 'Enter on the retest',
      reason: 'The breakout faded',
      evidence: { symbol: 'XAUTUSD', day: '2026-12-14', asOf: null, planIds: [] },
      status: 'PROPOSED' as const,
      createdAt: '2026-12-15T00:00:00Z',
      decidedAt: null,
    }
    const list = vi.spyOn(learning, 'fetchProposals').mockResolvedValue([])
    const propose = vi.spyOn(learning, 'propose').mockImplementation(async () => {
      list.mockResolvedValue([saved])
      return saved
    })
    const decide = vi.spyOn(learning, 'decide').mockResolvedValue({ ...saved, status: 'REJECTED' })
    const user = userEvent.setup()
    renderPage()

    await user.click(screen.getByRole('button', { name: 'Load day' }))
    await user.click(await screen.findByRole('button', { name: /^Write an idea from/ }))
    await user.click(screen.getByRole('button', { name: 'Save idea' }))
    expect(screen.getByText('Give the idea a short name.')).toBeInTheDocument()
    expect(propose).not.toHaveBeenCalled()

    await user.type(screen.getByLabelText('Name'), 'Wait for the retest')
    await user.type(screen.getByLabelText('What would you change?'), 'Enter on the retest')
    await user.type(screen.getByLabelText('Why, from what you saw?'), 'The breakout faded')
    await user.click(screen.getByRole('button', { name: 'Save idea' }))

    expect(propose).toHaveBeenCalledWith(
      expect.objectContaining({
        title: 'Wait for the retest',
        symbol: 'XAUTUSD',
        day: '2026-12-14',
        planIds: [],
      }),
    )
    expect(await screen.findByText('Waiting for your decision')).toBeInTheDocument()
    await user.click(screen.getByRole('button', { name: 'Reject' }))
    expect(decide).toHaveBeenCalledWith('k-1', 'REJECTED')
  })

  it('isolates shadow observations by replay time and rewinds without exposing later retests', async () => {
    const day = sampleDay()
    const view = day.plans[0]
    view.plan.status = 'EXPIRED'
    view.plan.direction = 'SHORT'
    view.plan.target1 = 2640
    view.shadow = { state: 'RETEST', observedAt: at(94), close: 2648 }
    day.plans.push({
      ...view,
      plan: { ...view.plan, id: 9 },
      shadow: { state: 'DATA_GAP', observedAt: at(92), close: null },
    })
    vi.spyOn(api, 'fetchDayReplay').mockResolvedValue(day)
    const user = userEvent.setup()
    renderPage()
    await user.click(screen.getByRole('button', { name: 'Load day' }))
    await user.click(await screen.findByRole('button', { name: 'Shadow' }))
    const section = within(screen.getByLabelText("The AI's plans"))
    expect(section.getByText(/No shadow observations/)).toBeInTheDocument()
    const seek = (m: number) =>
      fireEvent.change(screen.getByRole('slider'), { target: { value: Date.parse(at(m)) / 1000 } })
    seek(92)
    expect(section.getByText(/Missing or duplicate minute/)).toBeInTheDocument()
    expect(section.queryByText(/Trigger retested/)).toBeNull()
    seek(98)
    expect(section.getByText(/240s after skip.*8.00 pts to TP1/)).toBeInTheDocument()
    expect(section.queryByText(/If left to run/)).toBeNull()
    await user.click(section.getByRole('button', { name: 'Jump to plan 7 Observed' }))
    expect(screen.getByLabelText('Replay time')).toHaveTextContent('01:34')
    await user.click(section.getByRole('button', { name: 'Jump to plan 7 Skipped' }))
    expect(section.getByText(/No shadow observations/)).toBeInTheDocument()
  })
})
