import { describe, expect, it } from 'vitest'
import type { SignalPolicy } from '../api/signalsTypes'
import { cadenceLines, gapText, sizingLines } from './signalPolicy'

const policy = (over: Partial<SignalPolicy['setupQuality']> = {}): SignalPolicy => ({
  aiReads: {
    enabled: true,
    symbols: ['XAUTUSD', 'BTCUSD'],
    everyMinutes: 15,
    fastEveryMinutes: 10,
    fastWindows: ['London open', 'New York open'],
    everyMinutesBySymbol: { BTCUSD: 60 },
  },
  setupQuality: {
    enabled: true,
    minConviction: 4,
    minScore: 75,
    needBigPicture: true,
    standardSharePct: 35,
    ...over,
  },
})
const name = (s: string) => (s === 'XAUTUSD' ? 'Gold' : 'Bitcoin')

describe('signalPolicy', () => {
  it('words a gap', () => {
    expect(gapText(15)).toBe('15 minutes')
    expect(gapText(60)).toBe('1 hour')
    expect(gapText(120)).toBe('2 hours')
    expect(gapText(1)).toBe('1 minute')
  })

  it('lists each market cadence', () => {
    expect(cadenceLines(policy(), name)).toEqual([
      'Gold: every 15 minutes, every 10 minutes in London open and New York open.',
      'Bitcoin: every 1 hour (not sped up in the opens).',
    ])
    const off = policy()
    off.aiReads.enabled = false
    expect(cadenceLines(off, name)[0]).toMatch(/does not read/)
  })

  it('uses the configured standard share, not a fixed half', () => {
    expect(sizingLines(policy())[1]).toBe('Standard setups risk 35% of it.')
    expect(sizingLines(policy())[0]).toContain('the 1h and 4h trends on its side')
    expect(sizingLines(policy({ standardSharePct: 100 }))[1]).toBe(
      'Standard setups also risk the full amount.',
    )
    expect(sizingLines(policy({ enabled: false }))).toEqual([
      'Setup grading is off: every trade risks your full per-trade amount.',
    ])
  })
})
