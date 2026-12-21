import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { fireEvent, render, screen, waitFor } from '@testing-library/react'
import { afterEach, it, expect, vi } from 'vitest'
import * as learning from '../api/learningApi'
import type { ForwardReport, ShadowReview } from '../api/forward'
import { ShadowDesk } from './ShadowDesk'

const report = {
  symbol: 'BTCUSD',
  days: 7,
  asOf: 1777777777,
  rolling: { expected: 995 },
  minPairs: 100,
  minChanges: 30,
} as ForwardReport
const study: ShadowReview = {
  version: 1,
  legacy: 5,
  gaps: 1,
  missedSlots: 30,
  pending: 2,
  recommendation: 'RESTORE_COVERAGE',
  queue: [
    {
      version: 1,
      entry: 1777777800,
      expires: 1777778700,
      regime: 'RANGING',
      high: 101,
      low: 95,
      target: 200,
      side: 1,
      choice: 'RECHECK',
      ranked: [
        { role: 'RECHECK', side: 1, samples: 32, room: 1.5, stressedMean: 2, reason: 'ELIGIBLE' },
      ],
    },
  ],
  recent: [],
  trials: [
    {
      period: 'Recent',
      pairs: 0,
      fills: 0,
      changes: 0,
      champion: 0,
      challenger: 0,
      stressedChampion: 0,
      stressedChallenger: 0,
      drawdown: 0,
      baseDrawdown: 0,
      status: 'COLLECT',
    },
  ],
  paper: { eligible: 0, matched: 0, baselineR: null, filteredR: null, stressedFilteredR: null },
}
function show() {
  render(
    <QueryClientProvider client={new QueryClient()}>
      <ShadowDesk report={report} study={study} />
    </QueryClientProvider>,
  )
}
afterEach(() => vi.restoreAllMocks())
it('displays a bounded follow-up and leaves absent paper results unscored', () => {
  show()
  expect(screen.getByText(/83 hourly pairs/)).toBeVisible()
  expect(screen.getByText(/original wick at 95.00/)).toBeVisible()
  fireEvent.click(screen.getByText(/Champion and challenger/))
  expect(screen.getByText(/Mean net R — → —/)).toBeVisible()
  expect(screen.getByText(/30 missing comparison slots/)).toBeVisible()
})
it('requires an explicit save and keeps the private review history', async () => {
  vi.spyOn(learning, 'fetchProposals').mockResolvedValue([])
  const save = vi.spyOn(learning, 'propose').mockImplementation(async (d) => ({
    id: 1,
    key: 'key',
    version: 1,
    title: d.title,
    reason: d.reason,
    change: d.change,
    evidence: d,
    status: 'PROPOSED',
    createdAt: '',
    decidedAt: null,
  }))
  show()
  fireEvent.click(screen.getByText(/Private proposal and decisions/))
  const button = await screen.findByText('Save private proposal')
  await waitFor(() => expect(button).toBeEnabled())
  expect(save).not.toHaveBeenCalled()
  fireEvent.click(button)
  await screen.findByText('Proposal recorded')
  expect(save.mock.calls[0][0].symbol).toBe('BTCUSD')
  expect(save.mock.calls[0][0].reason).toContain('30 missing slots')
})

it('compares frozen choices by period and excludes missing alternatives', () => {
  const group = {
    choice: 'RECHECK',
    reference: 'SWEEP',
    reason: 'ALIGNED',
    slots: 2,
    observations: 3,
    unavailable: 0,
    better: 1,
    worse: 2,
    skippedWins: 0,
    avoidedLosses: 0,
    netDelta: 2,
    stressedDelta: -1,
  }
  const trials = [
    {
      ...study.trials[0],
      attribution: {
        routes: [group],
        alternatives: [
          {
            ...group,
            choice: 'PASS',
            reference: 'RECHECK',
            reason: 'SPARSE',
            observations: 0,
            unavailable: 1,
            better: 0,
            worse: 0,
            netDelta: 0,
            stressedDelta: 0,
          },
        ],
      },
    },
    { ...study.trials[0], period: 'Prior', attribution: { routes: [], alternatives: [] } },
  ]
  render(
    <QueryClientProvider client={new QueryClient()}>
      <ShadowDesk report={report} study={{ ...study, trials }} />
    </QueryClientProvider>,
  )
  fireEvent.click(screen.getByText(/Selection drivers/))
  expect(screen.getByText('aligned · 10 min')).toBeVisible()
  expect(screen.getByText('+2.00')).toBeVisible()
  expect(screen.getByText('-1.00')).toBeVisible()
  fireEvent.click(screen.getByText('Rejected candidates'))
  expect(screen.getByText('PASS vs RECHECK')).toBeVisible()
  expect(screen.getByText('0 / 1')).toBeVisible()
  expect(screen.queryByText('+0.00')).toBeNull()
  fireEvent.change(screen.getByLabelText('Selection period'), { target: { value: 'Prior' } })
  expect(screen.getByText(/No comparisons available/)).toBeVisible()
})
