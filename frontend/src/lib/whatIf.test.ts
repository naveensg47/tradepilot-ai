import { describe, expect, it } from 'vitest'
import type { WhatIfScenario } from '../api/reportsTypes'
import { formatR, rename, rTone, scenariosOf } from './whatIf'

const base: WhatIfScenario = {
  key: 'symbol-xautusd',
  label: 'XAUTUSD only',
  group: 'instrument',
  calls: 3,
  wins: 2,
  losses: 1,
  winRatePct: 66.7,
  totalR: 1.5,
  averageR: 0.5,
  maxDrawdownR: 1,
  estimate: false,
}

describe('whatIf', () => {
  it('formats R with a sign', () => {
    expect(formatR(1.254)).toBe('+1.25 R')
    expect(formatR(-0.5)).toBe('−0.50 R')
    expect(formatR(0)).toBe('0.00 R')
    expect(formatR(null)).toBe('–')
    expect(rTone(-1)).toBe('text-rose-300')
  })

  it('keeps one group, drops empty ones and names instruments', () => {
    const list = scenariosOf(
      [
        base,
        { ...base, key: 'symbol-btcusd', label: 'BTCUSD only', calls: 0 },
        { ...base, group: 'side' },
      ],
      'instrument',
      { XAUTUSD: 'Gold' },
    )
    expect(list.map((s) => s.label)).toEqual(['Gold only'])
    expect(rename('XAUTUSD only averaged', { XAUTUSD: 'Gold' })).toBe('Gold only averaged')
  })
})
