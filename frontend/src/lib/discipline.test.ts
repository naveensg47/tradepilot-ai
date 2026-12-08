import { describe, expect, it } from 'vitest'
import type { DisciplineSettingRow } from '../api/autopilotTypes'
import { changeEffect, formatClock, lossToday, meterFraction, stateTone } from './discipline'

/** A "lower is stricter" limit like trades per day, currently 4. */
const TRADES: DisciplineSettingRow = {
  key: 'maxTradesPerDay',
  label: 'Trades per day',
  value: '4',
  min: '1',
  max: '20',
  stricter: 'LOWER',
  pendingValue: null,
  pendingAppliesAt: null,
}

describe('changeEffect', () => {
  it('applies a stricter value now and waits with a looser one', () => {
    expect(changeEffect(TRADES, '3')).toBe('now')
    expect(changeEffect(TRADES, '6')).toBe('at-reset')
    expect(changeEffect(TRADES, '4')).toBe('none')
  })

  it('treats a higher minimum score as stricter', () => {
    const score = { ...TRADES, value: '60', min: '0', max: '100', stricter: 'HIGHER' as const }
    expect(changeEffect(score, '70')).toBe('now')
    expect(changeEffect(score, '50')).toBe('at-reset')
  })

  it('rejects empty and out-of-range input', () => {
    expect(changeEffect(TRADES, '')).toBe('invalid')
    expect(changeEffect(TRADES, '25')).toBe('invalid')
    expect(changeEffect(TRADES, 'abc')).toBe('invalid')
  })
})

describe('meters', () => {
  it('caps the fraction at one and ignores gains', () => {
    expect(meterFraction(150, 300)).toBe(0.5)
    expect(meterFraction(400, 300)).toBe(1)
    expect(meterFraction(10, 0)).toBe(0)
    expect(lossToday(-120)).toBe(120)
    expect(lossToday(80)).toBe(0)
  })
})

describe('stateTone', () => {
  it('is green only when trading is allowed', () => {
    expect(stateTone('ACTIVE')).toBe('ok')
    expect(stateTone('COOLDOWN')).toBe('wait')
    expect(stateTone('LOCKED_FOR_DAY')).toBe('stop')
    expect(stateTone('KILLED')).toBe('stop')
  })
})

describe('formatClock', () => {
  it('adds "tomorrow" for a time on the next day', () => {
    const now = new Date(2026, 11, 8, 23, 0).getTime()
    const midnight = new Date(2026, 11, 9, 0, 0).toISOString()
    expect(formatClock(midnight, now)).toMatch(/00:00 tomorrow$/)
    expect(formatClock(null, now)).toBe('—')
  })
})
