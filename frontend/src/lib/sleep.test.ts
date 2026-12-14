import { describe, expect, it } from 'vitest'
import { hhmm, isOvernight, localInputToIso, presetUntil } from './sleep'

describe('sleep helpers', () => {
  it('trims server times for the time inputs', () => {
    expect(hhmm('23:30:00')).toBe('23:30')
    expect(hhmm('07:00')).toBe('07:00')
  })

  it('adds the preset hours', () => {
    expect(presetUntil(2, Date.parse('2026-12-14T10:00:00Z'))).toBe('2026-12-14T12:00:00.000Z')
  })

  it('reads a local date-time input', () => {
    expect(localInputToIso('')).toBeNull()
    expect(localInputToIso('nonsense')).toBeNull()
    expect(localInputToIso('2026-12-15T07:00')).toBe(new Date('2026-12-15T07:00').toISOString())
  })

  it('tells an overnight schedule', () => {
    expect(isOvernight('23:30', '07:00')).toBe(true)
    expect(isOvernight('09:00', '17:00')).toBe(false)
  })
})
