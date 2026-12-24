import { describe, expect, it } from 'vitest'
import type { PriceActionSnapshot, ReadyTrade } from '../api/insightsTypes'
import {
  keyLevelLines,
  readyPoints,
  readyTargets,
  readyTradeLines,
  readyTradeNote,
} from './chartLevels'

const read: PriceActionSnapshot = {
  structure: 'UP',
  lastSwingHigh: 3710,
  lastSwingLow: 3680,
  above: [
    { price: 3710, kind: 'PREVIOUS_DAY_HIGH' },
    { price: 3710, kind: 'SWING_HIGH' },
    { price: 3720, kind: 'ROUND_NUMBER' },
    { price: 3733, kind: 'SWING_HIGH' },
    { price: 3750, kind: 'ROUND_NUMBER' },
  ],
  below: [{ price: 3684, kind: 'TODAY_LOW' }],
  atr: 4,
  higherTimeframe: '1h',
  higherStructure: 'UP',
}

const buy: ReadyTrade = {
  id: 1,
  symbol: 'XAUTUSD',
  direction: 'LONG',
  setupType: 'BREAK_RETEST',
  conviction: 4,
  triggerPrice: '3711.0',
  stopPrice: '3703.0',
  target1: '3721.0',
  target2: '3729.0',
  target3: '0',
  reason: 'Break above yesterday high.',
  createdAt: '2026-12-11T10:00:00Z',
  expiresAt: '2026-12-11T11:00:00Z',
  sourceDecisionId: 9,
}

describe('keyLevelLines', () => {
  it('keeps the nearest three per side, one line per price, with plain names', () => {
    const lines = keyLevelLines(read)
    expect(lines.map((l) => [l.price, l.title])).toEqual([
      [3710, 'Yesterday high'],
      [3720, 'Round number'],
      [3733, 'Resistance'],
      [3684, 'Today low'],
    ])
    expect(lines.every((l) => l.kind === 'key' && l.note)).toBe(true)
  })

  it('draws nothing without a read', () => {
    expect(keyLevelLines(null)).toEqual([])
    expect(keyLevelLines(undefined)).toEqual([])
  })
})

describe('ready trades', () => {
  it('draws a dashed trigger line with the plan and reason as its note', () => {
    const [line] = readyTradeLines([buy])
    expect(line).toMatchObject({ price: 3711, title: 'Buy trigger', kind: 'readyLong' })
    expect(line.note).toBe(
      'Buy at 3711.0 · stop 3703.0 · targets 3721.0 / 3729.0. Break above yesterday high.',
    )
    expect(readyTradeLines([{ ...buy, direction: 'SHORT' }])[0].kind).toBe('readyShort')
  })

  it('names the trade type the AI gave the waiting trade (ADR-0114)', () => {
    const [line] = readyTradeLines([{ ...buy, tradeType: 'SWING' }])
    expect(line.title).toBe('Buy trigger (swing)')
    expect(line.note).toMatch(/^Swing: Buy at 3711.0/)
  })

  it('leaves out targets the AI did not give and measures points to TP1', () => {
    expect(readyTargets(buy)).toEqual(['3721.0', '3729.0'])
    expect(readyPoints(buy)).toBe(10)
    expect(readyTradeNote(buy, (p) => Number(p).toLocaleString('en-US'))).toContain(
      'Buy at 3,711 · stop 3,703',
    )
    expect(
      readyTradeNote({
        ...buy,
        strategy: {
          code: 'BREAK_RETEST',
          name: 'Break and retest',
          meaning: '',
          origin: 'AI_PLAN',
          originText: '',
          reason: null,
        },
      }),
    ).toContain('Strategy: Break and retest. Break above yesterday high.')
  })
})
