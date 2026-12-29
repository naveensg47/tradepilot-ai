import { describe, expect, it } from 'vitest'
import type { RobustnessReport } from '../api/researchTypes'
import { afterPickingFact, afterPickingText } from './afterPicking'

describe('afterPickingText', () => {
  it('compares what the search showed with what came after', () => {
    expect(afterPickingText('BTCUSD', 'SWING')?.summary).toBe(
      'Earlier Bitcoin picks that passed the older checks showed +$22 a trade in tests, then averaged -$16 in the next three months (per $100 risked, after costs).',
    )
    const gold = afterPickingText('XAUTUSD', 'INTRADAY')
    expect(gold?.summary).toContain('averaged +$1')
    expect(gold?.detail).toContain('gold futures prices')
  })

  it('does not lend the record to scalps or to other markets', () => {
    expect(afterPickingText('BTCUSD', 'SCALP')).toEqual({
      summary: 'Nobody has measured yet how scalps do after they are picked.',
      detail: null,
    })
    expect(afterPickingText('ETHUSD', 'SWING')).toBeNull()
  })
})

describe('afterPickingFact', () => {
  it('speaks only about strategies that passed every check', () => {
    const swing = { symbol: 'BTCUSD', style: 'SWING' as const }
    expect(afterPickingFact({ ...swing, verdict: 'HELD_UP' })).toContain('-$16')
    expect(afterPickingFact({ ...swing, verdict: 'PROMISING' })).toBeNull()
  })

  it('does not lend the older record to a strategy that beat luck', () => {
    const robustness = {
      checks: [{ code: 'BEATS_LUCK', passed: true, detail: '' }],
    } as unknown as RobustnessReport
    expect(
      afterPickingFact({ symbol: 'BTCUSD', style: 'SWING', verdict: 'HELD_UP', robustness }),
    ).toBeNull()
  })
})
