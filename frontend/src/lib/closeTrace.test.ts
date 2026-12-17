import { describe, expect, it } from 'vitest'
import type { CloseTrace } from '../api/reportsTypes'
import { closeTime, pathReason, stageCounts, stageTone } from './closeTrace'

const trace = (stages: CloseTrace['paths'][number]['stage'][]): CloseTrace => ({
  decisionId: 1,
  symbol: 'XAUTUSD',
  timeframe: '15m',
  closedAt: '2026-12-17T10:15:00Z',
  decidedAt: '2026-12-17T10:15:04Z',
  readSeconds: 4,
  aiLatencyMs: 2100,
  result: 'LOW_CONVICTION',
  detail: null,
  paths: stages.map((stage, i) => ({
    kind: i === 0 ? 'READ' : 'IDEA',
    ideaId: i === 0 ? null : i,
    stage,
    reason: null,
    secondsFromClose: null,
  })),
})

describe('closeTrace', () => {
  it('names veto codes and skip reasons in plain words and keeps free text', () => {
    const path = trace(['VETOED']).paths[0]
    expect(pathReason({ ...path, reason: 'DAILY_LOSS,RISK_TOO_SMALL' })).toBe(
      'Daily loss, Risk too small',
    )
    expect(pathReason({ ...path, reason: 'LOW_CONVICTION' })).toBe(
      'A possible trade, but not convincing enough.',
    )
    expect(pathReason({ ...path, reason: 'Insufficient margin' })).toBe('Insufficient margin')
    expect(pathReason({ ...path, reason: null })).toBeNull()
  })

  it('counts every path by stage, most first', () => {
    expect(stageCounts([trace(['PASSED', 'EXPIRED']), trace(['PASSED'])])).toEqual([
      { stage: 'PASSED', count: 2 },
      { stage: 'EXPIRED', count: 1 },
    ])
  })

  it('colours a fill green and a block amber', () => {
    expect(stageTone('FILLED')).toContain('emerald')
    expect(stageTone('VETOED')).toContain('amber')
    expect(stageTone('NOT_READ')).toContain('slate')
  })

  it('adds the day only when the close was not today', () => {
    const now = new Date('2026-12-17T12:00:00')
    expect(closeTime(new Date('2026-12-17T10:15:00').toISOString(), now)).toMatch(/^10:15$/)
    expect(closeTime(new Date('2026-12-16T10:15:00').toISOString(), now)).toMatch(/\D+ 10:15$/)
  })
})
