import { describe, expect, it } from 'vitest'
import type { Trade } from '../api/autopilotTypes'
import { tradeLadder } from './tradeLadder'

/** A buy from 100 with its stop at 90 and targets at 110, 120 and 130. */
const BUY = {
  direction: 'LONG',
  status: 'OPEN',
  entryPrice: '100',
  plannedEntry: '100',
  stopPrice: '90',
  takeProfitPrice: '130',
  target1: '110',
  target2: '120',
  plan: null,
} as unknown as Trade

describe('tradeLadder', () => {
  it('places entry, targets and price between the stop and the last target', () => {
    const ladder = tradeLadder(BUY, 115)!
    expect(ladder.steps.map((s) => [s.label, s.percent])).toEqual([
      ['SL', 0],
      ['Entry', 25],
      ['TP1', 50],
      ['TP2', 75],
      ['TP3', 100],
    ])
    expect(ladder.now).toBe(62.5)
    expect(ladder.winning).toBe(true)
  })

  it('names the only target of a fixed rule trade "Target", not TP3', () => {
    const plan = { exitPlan: 'MULTI_DAY', stage: 'INITIAL', stopNow: '90', target1: '130' }
    const labels = (t: Trade) => tradeLadder(t, 115)!.steps.map((s) => s.label)
    expect(labels({ ...BUY, plan } as unknown as Trade)).toEqual(['SL', 'Entry', 'Target'])
    const waiting = { ...BUY, target1: '130', target2: '130', target3: '130' } as Trade
    expect(labels(waiting)).toEqual(['SL', 'Entry', 'Target'])
  })

  it('mirrors a sell, so right is still better', () => {
    const sell = {
      ...BUY,
      direction: 'SHORT',
      stopPrice: '110',
      takeProfitPrice: '70',
      target1: '90',
      target2: '80',
    } as Trade
    const ladder = tradeLadder(sell, 105)!
    expect(ladder.now).toBe(12.5)
    expect(ladder.winning).toBe(false)
  })

  it('leaves the entry out once the stop has reached it, and keeps the price on the line', () => {
    const ladder = tradeLadder({ ...BUY, stopPrice: '100' } as Trade, 140)!
    expect(ladder.steps.map((s) => s.label)).toEqual(['SL', 'TP1', 'TP2', 'TP3'])
    expect(ladder.entry).toBe(0)
    expect(ladder.now).toBe(100)
  })

  it('draws nothing for an impossible range, and no price when it is not fresh', () => {
    expect(tradeLadder({ ...BUY, takeProfitPrice: '80' } as Trade, 100)).toBeNull()
    expect(tradeLadder(BUY, null)!.now).toBeNull()
  })
})
