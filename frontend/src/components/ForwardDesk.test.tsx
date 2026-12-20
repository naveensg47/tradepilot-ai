import { render, screen, fireEvent } from '@testing-library/react'
import { it, expect } from 'vitest'
import { Attribution, Evidence, ForecastLine } from './ForwardDesk'
import type { Forecast, ForwardReport } from '../api/forward'

const f: Forecast = {
  entry: 100,
  session: 'Asia',
  regime: 'Range',
  ai: null,
  sweep: -1,
  breakout: 0,
  watch: 0,
  fragile: false,
  up: 50,
  down: null,
  target: 10,
  friction: 1,
}
it('separates missing history and AI from a decline and qualifies the correct direction after costs', () => {
  const { rerender } = render(<ForecastLine f={f} />)
  expect(screen.getByText('AI · Absent')).toBeInTheDocument()
  expect(screen.getByText(/Unrated/)).toBeInTheDocument()
  rerender(<ForecastLine f={{ ...f, ai: 0, down: 10 }} />)
  expect(screen.getByText('AI · Flat')).toBeInTheDocument()
  expect(screen.getByText(/Below threshold/)).toBeInTheDocument()
  rerender(<ForecastLine f={{ ...f, down: 11 }} />)
  expect(screen.getByText(/Qualified/)).toBeInTheDocument()
})
it('changes cohorts without filtering private totals or treating a gap as scored', () => {
  const r = fixture()
  render(<Evidence report={r} />)
  expect(screen.getByText('0 paired')).toBeInTheDocument()
  fireEvent.change(screen.getByLabelText('Market cohort'), {
    target: { value: 'session · London' },
  })
  expect(screen.getByText('3 paired')).toBeInTheDocument()
  expect(screen.getByText(/7 accepted/)).toBeInTheDocument()
  expect(screen.getByText(/· Gap/)).toBeInTheDocument()
})

it('shows missing intervals separately from overdue observations and explains declined sweeps', () => {
  render(
    <Attribution
      audit={{
        lastEntry: 300,
        missingSlots: 4,
        overdue: 2,
        absent: 3,
        declines: 5,
        directional: 1,
        comparisons: [
          {
            kind: 'DECLINED',
            count: 2,
            profitableTechnical: 1,
            losingTechnical: 1,
            technicalMean: 1,
            aiMean: 0,
            delta: -1,
            stressedDelta: 0.5,
          },
        ],
      }}
    />,
  )
  expect(screen.getByText(/4 uncaptured/)).toBeInTheDocument()
  expect(screen.getByText(/2 unresolved/)).toBeInTheDocument()
  fireEvent.click(screen.getByText(/Where did AI/))
  expect(screen.getByText(/AI declined a sweep · 2/)).toBeVisible()
  expect(screen.getByText(/AI minus Technical · -1.00 · 1.5× costs 0.50/)).toBeVisible()
})

function fixture() {
  const g = {
    dimension: 'session',
    label: 'Asia',
    captured: 2,
    pending: 1,
    gaps: 1,
    paired: 0,
    watched: 0,
    confirmed: 0,
    watchScored: 0,
    fragile: 0,
    failedFragile: 0,
    firm: 0,
    failedFirm: 0,
    qualified: 0,
    below: 0,
    qualifiedMean: null,
    belowMean: null,
    roles: [],
  }
  const r: ForwardReport = {
    symbol: 'BTCUSD',
    days: 7,
    asOf: 200,
    minPairs: 100,
    minChanges: 30,
    groups: [g, { ...g, label: 'London', captured: 5, paired: 3 }],
    recent: [
      { forecast: f, decisionId: null, outcome: { gap: true, failed: null, watchConfirmed: null } },
    ],
    account: {
      accepted: 7,
      rejected: 4,
      missed: 2,
      paperExpired: 1,
      closed: 0,
      paperR: null,
      netR: null,
      stressedR: null,
      plansExpired: 1,
      invalidated: 0,
    },
  }
  return r
}

it('separates delayed bars from missing captures and counts absent verdicts', () => {
  const r = fixture()
  r.groups[0].dimension = 'overall'
  r.asOf = 1200
  r.health = {
    lastCapture: 500,
    lastBarClose: 600,
    lastVerdict: null,
    marketClosed: 1,
    noSource: 1,
    otherAbsent: 0,
    maturing: 0,
    retryWindow: 0,
    overdue: 1,
  }
  const { rerender } = render(<Evidence report={r} />)
  expect(screen.getByText(/5m candles missing/)).toBeVisible()
  expect(screen.getByText(/1 market closed · 1 unlinked/)).toBeVisible()
  expect(screen.getByText(/100 more needed/)).toBeVisible()
  r.health.lastBarClose = 1200
  rerender(<Evidence report={r} />)
  expect(screen.getByText('Capture missing or delayed')).toBeVisible()
  r.health.lastCapture = 1150
  rerender(<Evidence report={r} />)
  expect(screen.getByText('Resolution overdue')).toBeVisible()
  r.health.overdue = 0
  rerender(<Evidence report={r} />)
  expect(screen.getByText('Recent capture')).toBeVisible()
})

it('separates hypothetical declines from personal order paths and preserves unrated reads', () => {
  const r = fixture()
  r.groups[0].study = {
    bands: [{ rating: 0, count: 2, positive: 1, mean: 1, stressed: -1, delta: 2 }],
    states: { GAP: 1 },
    comparable: 0,
    passedWins: 0,
    avoidedLosses: 0,
    immediate: null,
    immediateStress: null,
    delayed: null,
    delayedStress: null,
  }
  r.paths = [
    {
      verdict: 'DECLINE',
      mode: 'PAPER',
      route: 'PLAN',
      checks: 1,
      allowed: 1,
      opened: 0,
      closed: 0,
    },
  ]
  render(<Evidence report={r} />)
  fireEvent.click(screen.getByText('Conviction and net outcomes'))
  expect(screen.getByText('Unrated · 1/2 positive')).toBeVisible()
  fireEvent.click(screen.getByText(/15m reassessment/))
  expect(screen.getByText(/Reassess —/)).toBeVisible()
  fireEvent.click(screen.getByText(/My linked checks/))
  expect(screen.getByText('PAPER · DECLINE → PLAN')).toBeVisible()
})

it('flags incomplete periods, changes regimes and isolates mode-specific results', () => {
  const r: ForwardReport = fixture()
  const prior = { samples: 30, wins: 20, mean: 2, stressed: 1 }
  const recent = { samples: 30, wins: 12, mean: -1, stressed: -2 }
  r.rolling = {
    start: 0,
    split: 18000,
    end: 32400,
    expected: 48,
    priorResolved: 30,
    recentResolved: 30,
    comparisons: [
      { role: 'Technical', prior, recent, regime: '', state: 'DECLINING' },
      {
        role: 'Technical',
        prior,
        recent: { samples: 0, wins: 0, mean: null, stressed: null },
        regime: 'Range',
        state: 'SPARSE',
      },
    ],
  }
  r.timing = [
    {
      route: 'plan',
      mode: 'PAPER',
      result: 'over_60s',
      samples: 2,
      paperClosed: 1,
      paperR: 0.5,
      exchangeClosed: 0,
      realized: null,
      decisionCheck: 10,
      checkFillP95: 90,
      decisionFill: 100,
    },
  ]
  render(<Evidence report={r} />)
  fireEvent.click(screen.getByText(/Rolling review/))
  expect(screen.getByText(/Partial coverage/)).toBeVisible()
  expect(screen.getByText('Lower')).toBeVisible()
  fireEvent.change(screen.getByLabelText('Review regime'), { target: { value: 'Range' } })
  expect(screen.getByText('Sparse')).toBeVisible()
  expect(screen.queryByText('Lower')).toBeNull()
  fireEvent.click(screen.getByText(/My execution timing/))
  expect(screen.getByText('1 closed · 0.50 R')).toBeVisible()
  expect(screen.getByText(/activation p95 · 90.00 s/)).toBeVisible()
})
