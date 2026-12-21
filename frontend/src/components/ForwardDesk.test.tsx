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
  expect(screen.getByText('AI · No answer')).toBeInTheDocument()
  expect(screen.getByText(/Not rated/)).toBeInTheDocument()
  rerender(<ForecastLine f={{ ...f, ai: 0, down: 10 }} />)
  expect(screen.getByText('AI · Stay out')).toBeInTheDocument()
  expect(screen.getByText(/Too small/)).toBeInTheDocument()
  rerender(<ForecastLine f={{ ...f, down: 11 }} />)
  expect(screen.getByText(/Big enough/)).toBeInTheDocument()
})
it('changes cohorts without filtering private totals or treating a gap as scored', () => {
  const r = fixture()
  render(<Evidence report={r} />)
  expect(screen.getByText('0 side-by-side')).toBeInTheDocument()
  fireEvent.change(screen.getByLabelText('Market group'), {
    target: { value: 'session · London' },
  })
  expect(screen.getByText('3 side-by-side')).toBeInTheDocument()
  expect(screen.getByText(/7 let through/)).toBeInTheDocument()
  expect(screen.getByText(/· Missing data/)).toBeInTheDocument()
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
  expect(screen.getByText(/4 missing 5-minute moments/)).toBeInTheDocument()
  expect(screen.getByText(/2 still without a result/)).toBeInTheDocument()
  fireEvent.click(screen.getByText(/Where did the AI/))
  expect(screen.getByText(/AI said no to a stop-hunt reversal · 2/)).toBeVisible()
  expect(screen.getByText(/AI better by -1.00 · with 50% higher costs 0.50/)).toBeVisible()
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
  expect(screen.getByText(/5-minute candles missing/)).toBeVisible()
  expect(screen.getByText(/1 market closed · 1 no AI call found/)).toBeVisible()
  expect(screen.getByText(/100 more needed/)).toBeVisible()
  r.health.lastBarClose = 1200
  rerender(<Evidence report={r} />)
  expect(screen.getByText('Recording missing or late')).toBeVisible()
  r.health.lastCapture = 1150
  rerender(<Evidence report={r} />)
  expect(screen.getByText('Results overdue')).toBeVisible()
  r.health.overdue = 0
  rerender(<Evidence report={r} />)
  expect(screen.getByText('Up to date')).toBeVisible()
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
  fireEvent.click(screen.getByText('Did higher AI confidence do better?'))
  expect(screen.getByText('No rating · 1 of 2 made money')).toBeVisible()
  fireEvent.click(screen.getByText(/second look 15 minutes later/))
  expect(screen.getByText(/Second look —/)).toBeVisible()
  fireEvent.click(screen.getByText(/What happened after each AI call/))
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
  fireEvent.click(screen.getByText(/Recent vs earlier/))
  expect(screen.getByText(/Some results missing/)).toBeVisible()
  expect(screen.getByText('Worse')).toBeVisible()
  fireEvent.change(screen.getByLabelText('Market kind'), { target: { value: 'Range' } })
  expect(screen.getByText('Too few')).toBeVisible()
  expect(screen.queryByText('Worse')).toBeNull()
  fireEvent.click(screen.getByText(/How fast your account acted/))
  expect(screen.getByText('1 closed · 0.50 R')).toBeVisible()
  expect(screen.getByText(/paper start, slowest 1 in 20 · 90.00 s/)).toBeVisible()
})

it('keeps regime replay on hold and shows unavailable private evidence', () => {
  const r = fixture()
  const trial = {
    pairs: 2,
    changed: 1,
    original: -1,
    filtered: 2,
    stressedOriginal: -2,
    stressedFiltered: 1,
    originalDrawdown: 3,
    filteredDrawdown: 0,
    originalStressDrawdown: 4,
    filteredStressDrawdown: 0,
  }
  r.adaptive = {
    supply: {
      picks: 12,
      directional: 2,
      watched: 5,
      candidates: 8,
      thin: 6,
      floor: 30,
      maximum: 40,
      reasons: { COST_SHORTFALL: 6, ELIGIBLE: 2 },
    },
    cutoff: 300,
    prior: 1,
    expectedPrior: 2,
    expectedRecent: 3,
    rules: [
      {
        regime: 'Range',
        route: 'BREAKOUT',
        fills: 30,
        net: -5,
        stress: -8,
        pause: true,
        laterFills: 1,
        laterNet: -3,
        laterStress: -4,
      },
    ],
    recent: trial,
    hourly: { ...trial, pairs: 0, changed: 0 },
    paper: {
      matched: 0,
      retained: 0,
      originalR: null,
      filteredR: null,
      originalStressR: null,
      filteredStressR: null,
    },
    blockers: ['Private paper comparison'],
  }
  render(<Evidence report={r} />)
  fireEvent.click(screen.getByText(/Regime replay · HOLD/))
  expect(screen.getByText(/6 below the 30-example minimum/)).toBeVisible()
  expect(screen.getByText('Insufficient room after costs')).toBeVisible()
  expect(screen.getByText('Skip in replay')).toBeVisible()
  expect(screen.getByText(/Net -1.00 → 2.00/)).toBeVisible()
  expect(screen.getByText(/Mean R — → —/)).toBeVisible()
  expect(screen.getByText(/Checks to resolve · Private paper comparison/)).toBeVisible()
})
