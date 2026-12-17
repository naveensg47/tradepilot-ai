import { describe, expect, it } from 'vitest'
import type { PlanComparison } from '../api/dayReplayTypes'
import type { LearningProposal } from '../api/learningTypes'
import { at, FROM, sampleDay } from './dayReplay.fixture'
import {
  actualLine,
  asOfInstant,
  draftProblem,
  evidenceLine,
  gapR,
  hypotheticalLine,
  plansKnownAt,
} from './replayLearning'

const row = (over: Partial<PlanComparison> = {}): PlanComparison => ({
  planId: 7,
  direction: 'LONG',
  planStatus: 'FIRED',
  hypothetical: 'WIN',
  hypotheticalR: 1.4,
  tradeId: 3,
  tradeStatus: 'CLOSED',
  actualR: 1.45,
  actualPnl: '24',
  ...over,
})

describe('replayLearning', () => {
  it('rounds the clock down to the minute', () => {
    expect(asOfInstant(FROM + 125)).toBe(new Date((FROM + 120) * 1000).toISOString())
  })

  it('cites only plans drawn by the moment', () => {
    const day = sampleDay()
    expect(plansKnownAt(day, FROM + 69 * 60)).toEqual([])
    expect(plansKnownAt(day, Date.parse(at(70)) / 1000)).toEqual([7])
  })

  it('describes the real trade', () => {
    expect(actualLine(row())).toBe('Traded: +1.45 R')
    expect(
      actualLine(row({ tradeId: null, tradeStatus: null, actualR: null, planStatus: 'EXPIRED' })),
    ).toBe('Not traded')
    expect(actualLine(row({ tradeId: null, tradeStatus: null, actualR: null }))).toBe(
      'Fired, no trade recorded',
    )
    expect(actualLine(row({ actualR: null, tradeStatus: 'OPEN' }))).toBe('Trade still open')
  })

  it('describes the plan left to run and the gap', () => {
    expect(hypotheticalLine(row())).toBe('would have won (+1.40 R)')
    expect(hypotheticalLine(row({ hypothetical: null }))).toBe('Unknown')
    expect(gapR(row())).toBe(0.05)
    expect(gapR(row({ actualR: null }))).toBeNull()
  })

  it('explains what a draft is missing', () => {
    expect(draftProblem({ title: ' ', change: 'x', reason: 'y' })).toBe(
      'Give the idea a short name.',
    )
    expect(draftProblem({ title: 'a', change: '', reason: 'y' })).toBe('Say what you would change.')
    expect(draftProblem({ title: 'a', change: 'x', reason: '' })).toBe(
      'Say why, from what you saw.',
    )
    expect(draftProblem({ title: 'a'.repeat(121), change: 'x', reason: 'y' })).toMatch(/under 120/)
    expect(draftProblem({ title: 'a', change: 'x', reason: 'y' })).toBeNull()
  })

  it('names where an idea came from', () => {
    const p = {
      evidence: {
        symbol: 'XAUTUSD',
        day: '2026-12-14',
        asOf: '2026-12-14T04:45:00Z',
        planIds: [7, 8],
      },
    } as LearningProposal
    expect(evidenceLine(p, () => 'Gold')).toBe('Gold · 2026-12-14 at 10:15 · 2 plans')
    const none = {
      evidence: { symbol: null, day: null, asOf: null, planIds: [] },
    } as unknown as LearningProposal
    expect(evidenceLine(none, () => 'Gold')).toBe('No replay attached')
  })
})
