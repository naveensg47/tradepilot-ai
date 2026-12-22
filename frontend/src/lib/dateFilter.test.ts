import { describe, expect, it } from 'vitest'
import {
  addDays,
  dateFilterPhrase,
  dateFilterText,
  dayOf,
  filterRange,
  isDay,
  parseDateFilter,
  whenText,
} from './dateFilter'

describe('dateFilter', () => {
  it('starts a new day at midnight in India, not in UTC', () => {
    expect(dayOf(Date.parse('2026-12-21T18:29:59Z'))).toBe('2026-12-21')
    expect(dayOf(Date.parse('2026-12-21T18:30:00Z'))).toBe('2026-12-22')
  })

  it('covers whole Indian days, the last one included', () => {
    const today = '2026-12-22'
    expect(filterRange({ preset: 'any' }, today)).toEqual({})
    expect(filterRange({ preset: 'today' }, today)).toEqual({
      from: '2026-12-21T18:30:00.000Z',
      to: '2026-12-22T18:30:00.000Z',
    })
    expect(filterRange({ preset: 'yesterday' }, today)).toEqual({
      from: '2026-12-20T18:30:00.000Z',
      to: '2026-12-21T18:30:00.000Z',
    })
    expect(filterRange({ preset: '7d' }, today).from).toBe('2026-12-15T18:30:00.000Z')
    expect(filterRange({ preset: 'custom', from: '2026-12-01', to: '2026-12-02' }, today)).toEqual({
      from: '2026-11-30T18:30:00.000Z',
      to: '2026-12-02T18:30:00.000Z',
    })
  })

  it('crosses month and year ends', () => {
    expect(addDays('2027-01-01', -1)).toBe('2026-12-31')
    expect(addDays('2028-02-28', 1)).toBe('2028-02-29')
  })

  it('reads back what it writes to the address and ignores nonsense', () => {
    const custom = { preset: 'custom', from: '2026-12-20', to: '2026-12-21' } as const
    expect(parseDateFilter(dateFilterText(custom), 'any')).toEqual(custom)
    expect(parseDateFilter('yesterday', 'any')).toEqual({ preset: 'yesterday' })
    for (const bad of [
      null,
      '',
      'toString',
      '2026-12-21',
      '2026-12-21..2026-12-20',
      '2026-02-30..2026-03-01',
    ]) {
      expect(parseDateFilter(bad, '7d')).toEqual({ preset: '7d' })
    }
  })

  it('does not take a half-typed year for a day', () => {
    expect(isDay('0202-12-21')).toBe(false)
    expect(isDay('2026-12-21')).toBe(true)
  })

  it('says the filter in words', () => {
    expect(dateFilterPhrase({ preset: '7d' })).toBe('in the last 7 days')
    expect(dateFilterPhrase({ preset: 'custom', from: '2026-12-21', to: '2026-12-21' })).toBe(
      'on 21 Dec 2026',
    )
  })

  it('shows an age for recent rows and the Indian day and time for older ones', () => {
    const now = Date.parse('2026-12-22T06:00:00Z')
    expect(whenText('2026-12-22T04:00:00Z', now)).toBe('2 h ago')
    expect(whenText('2026-12-20T20:00:00Z', now)).toBe('21 Dec, 01:30')
    expect(whenText(null, now)).toBe('—')
  })
})
