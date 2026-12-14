import { describe, expect, it } from 'vitest'
import type { FunnelStep } from '../api/reportsTypes'
import {
  biggestDrop,
  formatSeconds,
  formatSlippage,
  keptFromPrevious,
  labelOf,
} from './opportunity'

/** A funnel step with only a total. */
const step = (key: string, total: number): FunnelStep => ({ key, label: key, total, bySymbol: {} })

describe('opportunity helpers', () => {
  it('labels codes in plain language', () => {
    expect(labelOf('XAUTUSD')).toBe('Gold')
    expect(labelOf('REPLACED')).toBe('Replaced by a newer idea')
    expect(labelOf('LOW_RR')).toBe('Low rr')
  })

  it('formats durations and slippage', () => {
    expect(formatSeconds(45)).toBe('45 s')
    expect(formatSeconds(600)).toBe('10 min')
    expect(formatSeconds(9000)).toBe('2.5 h')
    expect(formatSlippage(0.25)).toBe('0.25 worse')
    expect(formatSlippage(-12)).toBe('12.0 better')
    expect(formatSlippage(0)).toBe('exact')
  })

  it('finds the step where the most is lost, ignoring tiny steps', () => {
    const steps = [
      step('READS', 40),
      step('IDEAS', 80),
      step('TRIGGERED', 10),
      step('SENT', 2),
      step('FILLED', 0),
    ]
    expect(keptFromPrevious(steps, 2)).toBe(12.5)
    expect(biggestDrop(steps)?.key).toBe('TRIGGERED')
  })
})
