import { describe, expect, it } from 'vitest'
import type { DisciplineSettingRow } from '../api/autopilotTypes'
import {
  changeEffect,
  recoveryLine,
  configuredValue,
  configuredValues,
  editedValues,
  looseLimits,
  looseLimitsTitle,
  looseness,
  settingsVersion,
  formatClock,
  goodDayLine,
  lossToday,
  meterFraction,
  rowChange,
  stateTone,
} from './discipline'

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

  it('treats 0 as off for "protect a good day": on is stricter, off is looser', () => {
    const good = { ...TRADES, value: '2', min: '0', max: '50', offAtZero: true }
    expect(changeEffect(good, '1')).toBe('now')
    expect(changeEffect(good, '3')).toBe('at-reset')
    expect(changeEffect(good, '0')).toBe('at-reset')
    expect(changeEffect({ ...good, value: '0' }, '2')).toBe('now')
  })

  it('rejects empty and out-of-range input', () => {
    expect(changeEffect(TRADES, '')).toBe('invalid')
    expect(changeEffect(TRADES, '25')).toBe('invalid')
    expect(changeEffect(TRADES, 'abc')).toBe('invalid')
  })
})

describe('rowChange (R04: unrelated edits keep waiting changes)', () => {
  const waiting = { ...TRADES, pendingValue: '6', pendingAppliesAt: '2026-12-16T18:30:00Z' }

  it('starts from the waiting value and sends nothing when it is left alone', () => {
    expect(configuredValue(waiting)).toBe('6')
    expect(configuredValue(TRADES)).toBe('4')
    expect(rowChange(waiting, '6')).toBe('none')
    expect(rowChange(TRADES, '4')).toBe('none')
  })

  it('withdraws only when set back to the value in force', () => {
    expect(rowChange(waiting, '4')).toBe('withdraw')
    expect(rowChange(waiting, '3')).toBe('now')
    expect(rowChange(waiting, '8')).toBe('at-reset')
  })

  it('refuses fractions for whole-number limits', () => {
    expect(changeEffect({ ...TRADES, whole: true }, '2.5')).toBe('invalid')
    expect(changeEffect(TRADES, '2.5')).toBe('now')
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

describe('goodDayLine', () => {
  const usd = (v: number) => `$${v}`
  const base = {
    on: true,
    target: 200,
    protectedNow: false,
    action: 'HALF_SIZE' as const,
    riskPct: 3,
  }

  it('explains the rule before it applies, without promising a profit', () => {
    expect(goodDayLine(base, usd)?.text).toBe(
      'Once today is up $200, the rest of the day trades at half size.',
    )
    expect(goodDayLine({ ...base, action: 'STOP' }, usd)?.text).toMatch(/stops for the day/)
  })

  it('says what changed once the day is protected', () => {
    const line = goodDayLine({ ...base, protectedNow: true, riskPct: 1.5 }, usd)
    expect(line?.protectedNow).toBe(true)
    expect(line?.text).toMatch(/use a smaller size \(up to 1\.5% risk each\) until midnight/)
  })

  it('is hidden when off or on an older server', () => {
    expect(goodDayLine({ ...base, on: false, target: null }, usd)).toBeNull()
    expect(goodDayLine(undefined, usd)).toBeNull()
  })
})

describe('recoveryLine (ADR-0110)', () => {
  const usd = (v: number) => `$${v.toFixed(2)}`
  const base = {
    on: true,
    brakePct: 5,
    recovering: false,
    peak: 10400,
    balance: 10200,
    fallPct: 1.92,
    recoverAt: null,
    riskPct: 3,
  }

  it('is hidden when the brake is off or the server is older', () => {
    expect(recoveryLine(undefined, usd)).toBeNull()
    expect(recoveryLine({ ...base, on: false, brakePct: null }, usd)).toBeNull()
  })

  it('says when it would start while trading normally', () => {
    expect(recoveryLine(base, usd)).toEqual({
      text: '1.92% below its best now. If the balance falls 5% below its best, trades go to half size until half is won back.',
      recovering: false,
    })
  })

  it('says why trades are smaller and when full size returns', () => {
    const line = recoveryLine(
      { ...base, recovering: true, balance: 9600, fallPct: 7.69, recoverAt: 10000, riskPct: 1.5 },
      usd,
    )
    expect(line?.recovering).toBe(true)
    expect(line?.text).toContain('7.69% below its best ($10400.00)')
    expect(line?.text).toContain(
      'use a smaller size (up to 1.5% risk each) until it is back to $10000.00',
    )
  })
})

describe('form start and changes elsewhere (U10)', () => {
  it('fingerprints values in force and waiting changes', () => {
    const waiting = { ...TRADES, pendingValue: '6', pendingAppliesAt: '2026-12-22T18:30:00Z' }
    expect(settingsVersion([TRADES])).not.toBe(settingsVersion([waiting]))
    expect(settingsVersion([TRADES])).toBe(settingsVersion([{ ...TRADES }]))
    expect(configuredValues([waiting])).toEqual({ maxTradesPerDay: '6' })
  })

  it('counts only real edits, comparing numbers as numbers', () => {
    expect(editedValues({ a: '3.0' }, { a: '3' })).toEqual({})
    expect(editedValues({ a: '2' }, { a: '3' })).toEqual({ a: '2' })
    expect(editedValues({ a: '' }, { a: '3' })).toEqual({ a: '' })
  })
})

describe('looseness (ADR-0163)', () => {
  /** A limit with its standard; lower is stricter unless said otherwise. */
  const row = (
    value: string,
    standard: string,
    over: Partial<DisciplineSettingRow> = {},
  ): DisciplineSettingRow => ({
    key: 'dailyLossPct',
    label: 'Daily loss limit',
    value,
    min: '0',
    max: '50',
    stricter: 'LOWER',
    pendingValue: null,
    pendingAppliesAt: null,
    standard,
    ...over,
  })

  it('compares a limit with the standard in its own direction', () => {
    expect(looseness(row('3', '3'))).toBeNull()
    expect(looseness(row('2', '3'))).toBeNull()
    expect(looseness(row('6', '3'))).toBe('a-little')
    expect(looseness(row('50', '3'))).toBe('much')
    expect(looseness(row('50', '60', { stricter: 'HIGHER' }))).toBe('a-little')
    expect(looseness(row('15', '60', { stricter: 'HIGHER' }))).toBe('much')
    expect(looseness(row('90', '60', { stricter: 'HIGHER' }))).toBeNull()
  })

  it('counts a rule that is switched off as much looser', () => {
    expect(looseness(row('0', '5', { offAtZero: true }))).toBe('much')
    expect(looseness(row('0', '30', { stricter: 'HIGHER' }))).toBe('much')
    expect(looseness(row('0', '3'))).toBeNull()
  })

  it('judges a typed value, and says nothing it cannot know', () => {
    expect(looseness(row('3', '3'), '20')).toBe('much')
    expect(looseness(row('3', '3'), '')).toBeNull()
    expect(looseness(row('3', '3'), 'abc')).toBeNull()
    // an older server sends no standard; "after a good day" has 0, which has no "times looser"
    expect(looseness({ ...row('50', '3'), standard: undefined })).toBeNull()
    expect(looseness(row('1', '0'))).toBeNull()
  })

  it('counts only the much looser limits in force', () => {
    const rows = [row('50', '3'), row('4', '3'), row('3', '3')]
    expect(looseLimits(rows)).toHaveLength(1)
    expect(looseLimits(undefined)).toEqual([])
    expect(looseLimitsTitle(0)).toBeNull()
    expect(looseLimitsTitle(1)).toBe('1 limit is much looser than standard')
    expect(looseLimitsTitle(4)).toBe('4 limits are much looser than standard')
  })
})
