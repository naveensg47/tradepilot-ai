import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it, vi } from 'vitest'
import * as api from '../api/aiTestApi'
import type {
  AiScoreboard,
  AiTest,
  AiTestOptions,
  VersionResult,
  VetoResult,
} from '../api/aiTestTypes'
import { AiTestTab } from './AiTestTab'

const OPTIONS: AiTestOptions = {
  unavailable: null,
  model: 'claude-opus-5-5',
  cleanFrom: '2026-07-01',
  symbols: ['BTCUSD', 'XAUTUSD'],
  versions: [
    { tag: 'live', name: 'Current instructions', summary: 'What it trades with.', live: true },
    { tag: 'first', name: 'Forecast first', summary: 'Forecasts before planning.', live: false },
  ],
  sizes: [
    { moments: 50, provablePct: 24.3 },
    { moments: 100, provablePct: 17.2 },
  ],
  dollarsPerRead: 0.04,
  maxCostFactor: 2,
  freeTodayUsd: 6.5,
}

const RUNNING: AiTest = {
  id: 7,
  status: 'RUNNING',
  active: true,
  request: { symbols: ['BTCUSD'], moments: 100, versions: ['live'] },
  note: 'Waiting for answers',
  estimatedUsd: 4,
  maxUsd: 8,
  spentUsd: 1.2,
  questions: 100,
  answered: 28,
  failed: 2,
  startedAt: '2026-12-26T06:00:00Z',
  finishedAt: null,
}

const LIVE: VersionResult = {
  tag: 'live',
  name: 'Current instructions',
  live: true,
  answers: 100,
  forecasts: {
    count: 90,
    rightPct: 54,
    chancePct: 50,
    marginPct: 13,
    provablePct: 18,
    verdict: 'NOT_PROVEN',
  },
  trades: {
    reads: 20,
    trades: 24,
    wonPct: 50,
    chanceWonPct: 47,
    averageR: -0.02,
    edgeR: 0.03,
    marginR: 0.4,
    verdict: 'TOO_FEW',
  },
}

const NO_VETO: VetoResult = {
  agreed: 0,
  rejected: 0,
  agreedR: 0,
  rejectedR: 0,
  allR: 0,
  leadR: 0,
  marginR: 0,
  verdict: 'TOO_FEW',
}

/** Shows the tab with the given answers from the backend. */
function show(
  options: AiTestOptions,
  tests: AiTest[] = [],
  board: AiScoreboard = { versions: [], comparisons: [], veto: NO_VETO },
) {
  vi.spyOn(api, 'fetchAiTestOptions').mockResolvedValue(options)
  vi.spyOn(api, 'fetchAiTests').mockResolvedValue(tests)
  vi.spyOn(api, 'fetchAiScoreboard').mockResolvedValue(board)
  render(
    <QueryClientProvider
      client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}
    >
      <AiTestTab />
    </QueryClientProvider>,
  )
}

describe('AiTestTab (ADR-0137)', () => {
  afterEach(() => vi.restoreAllMocks())

  it('shows the cost before starting and sends exactly what was chosen', async () => {
    const start = vi.spyOn(api, 'startAiTest').mockResolvedValue(RUNNING)
    show(OPTIONS)
    expect(await screen.findByRole('button', { name: 'Start for about $8.00' })).toBeEnabled()
    expect(screen.getByText(/Never more than \$16\.00/)).toBeInTheDocument()
    await userEvent.click(
      within(screen.getByRole('region', { name: 'Start a test' })).getByRole('button', {
        name: '50',
      }),
    )
    await userEvent.click(screen.getByRole('checkbox', { name: /Forecast first/ }))
    expect(screen.getByText(/right about 74% of the time/)).toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: 'Start for about $2.00' }))
    expect(start).toHaveBeenCalledWith({
      symbols: ['BTCUSD', 'XAUTUSD'],
      moments: 50,
      versions: ['live'],
    })
  })

  it('cannot start when the server says why not', async () => {
    show({ ...OPTIONS, unavailable: 'The AI is switched off.' })
    expect(await screen.findByText('The AI is switched off.')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: /^Start/ })).toBeDisabled()
  })

  it('shows a running test, its cost, and stops it', async () => {
    const stop = vi.spyOn(api, 'stopAiTest').mockResolvedValue({ ...RUNNING, active: false })
    show(OPTIONS, [RUNNING])
    expect(await screen.findByText('30 of 100 answers in')).toBeInTheDocument()
    expect(screen.getByText(/\$1\.20 is used or held back/)).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: /^Start/ })).not.toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: 'Stop the test' }))
    expect(stop).toHaveBeenCalledWith(7)
  })

  it('reads the free money again when a test ends', async () => {
    vi.spyOn(api, 'stopAiTest').mockResolvedValue({ ...RUNNING, active: false })
    show(OPTIONS, [RUNNING])
    await screen.findByText('30 of 100 answers in')
    vi.mocked(api.fetchAiTests).mockResolvedValue([
      { ...RUNNING, status: 'STOPPED', active: false },
    ])
    vi.mocked(api.fetchAiTestOptions).mockResolvedValue({ ...OPTIONS, freeTodayUsd: 2.5 })
    await userEvent.click(screen.getByRole('button', { name: 'Stop the test' }))
    expect(await screen.findByText(/\$2\.50 today/)).toBeInTheDocument()
  })

  it('says when a result can be luck or has too few trades', async () => {
    show(OPTIONS, [], { versions: [LIVE], comparisons: [], veto: NO_VETO })
    expect(await screen.findByText(/guessing gives 50%\. That can still be luck/)).toBeVisible()
    expect(screen.getByText(/Too few trades to judge/)).toBeInTheDocument()
  })

  it("tests the AI's veto on strategy trades and says what it cost or saved", async () => {
    const start = vi.spyOn(api, 'startAiTest').mockResolvedValue(RUNNING)
    show(OPTIONS, [], {
      versions: [],
      comparisons: [],
      veto: { ...NO_VETO, agreed: 40, rejected: 60, agreedR: 0.05, rejectedR: 0.2, allR: 0.14 },
    })
    await userEvent.click(
      await screen.findByRole('button', { name: 'Test the veto for about $4.00' }),
    )
    expect(start.mock.calls[0][0]).toMatchObject({ moments: 100, signals: true })
    expect(await screen.findByText(/It agreed with 40 of 100 past trades/)).toHaveTextContent(
      'turned down would have made +0.20R. Too few to judge.',
    )
  })
})
