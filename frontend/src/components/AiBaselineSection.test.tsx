import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen } from '@testing-library/react'
import { afterEach, describe, expect, it, vi } from 'vitest'
import * as api from '../api/reportsApi'
import type { BaselineComparison } from '../api/reportsTypes'
import { AiBaselineSection } from './AiBaselineSection'

const report: BaselineComparison = {
  from: '2026-12-10T12:00:00Z',
  to: '2026-12-17T12:00:00Z',
  closesAsked: 4,
  stances: { ENTER: 2, WAIT: 1, REJECT: 1 },
  aiUnavailable: 1,
  agreement: {
    bothSameSide: 1,
    oppositeSides: 1,
    aiOnly: 0,
    codeOnlyAiWaited: 1,
    codeOnlyAiRejected: 0,
    neither: 1,
  },
  ai: { setups: 2, scored: 2, wins: 1, losses: 1, totalR: 0.5, averageR: 0.25, unscored: 0 },
  code: { setups: 3, scored: 3, wins: 2, losses: 1, totalR: 3, averageR: 1, unscored: 0 },
  latency: { calls: 4, medianMillis: 2000, p90Millis: 4000, maxMillis: 4000 },
  promptVersions: { 'setup-judge-v10': 4 },
  holdBars: 24,
  truncated: false,
  assumptions: 'Code baseline: entered at the close price.',
}

/** Renders the section with a fresh cache. */
function renderSection() {
  render(
    <QueryClientProvider
      client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}
    >
      <AiBaselineSection />
    </QueryClientProvider>,
  )
}

describe('AiBaselineSection', () => {
  afterEach(() => vi.restoreAllMocks())

  it('shows both sides, the agreement and keeps a technical failure apart from a pass', async () => {
    vi.spyOn(api, 'fetchAiBaseline').mockResolvedValue(report)
    renderSection()
    expect(await screen.findByText('+0.5R')).toBeInTheDocument()
    expect(screen.getByText('+3R')).toBeInTheDocument()
    expect(screen.getByText(/entered 2,\s+waited with a plan 1,\s+passed 1/)).toBeInTheDocument()
    expect(screen.getByText(/a technical failure, not a pass/)).toBeInTheDocument()
    expect(screen.getByText('They disagreed on the side: 1')).toBeInTheDocument()
    expect(screen.getByText(/usually 2\.0 s/)).toBeInTheDocument()
    expect(screen.getByText(/setup-judge-v10 \(4\)/)).toBeInTheDocument()
  })

  it('says when the AI answered nothing', async () => {
    vi.spyOn(api, 'fetchAiBaseline').mockResolvedValue({ ...report, closesAsked: 0 })
    renderSection()
    expect(await screen.findByText(/answered no candle close/)).toBeInTheDocument()
  })
})
