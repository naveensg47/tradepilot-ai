import { describe, expect, it } from 'vitest'
import {
  formatWhen,
  formatAge,
  formatTimeLeft,
  formatCompact,
  formatDelay,
  formatNumber,
  formatPrice,
  formatPriceToTick,
  formatSpread,
  tickDecimals,
} from './format'

describe('formatPrice', () => {
  it('groups thousands and keeps every decimal exactly', () => {
    expect(formatPrice('67000.10')).toBe('67,000.10')
    expect(formatPrice('1234567.123456789')).toBe('1,234,567.123456789')
    expect(formatPrice('999')).toBe('999')
    expect(formatPrice('-1500.5')).toBe('-1,500.5')
  })

  it('shows a dash for missing or invalid values', () => {
    expect(formatPrice(null)).toBe('—')
    expect(formatPrice('abc')).toBe('—')
  })
})

describe('other formatters', () => {
  it('formats volume compactly', () => {
    expect(formatCompact('1520')).toBe('1.52K')
  })

  it('computes the spread without float noise', () => {
    expect(formatSpread('0.1', '0.3')).toBe('0.2')
    expect(formatSpread(null, '1')).toBe('—')
  })

  it('describes ages', () => {
    const now = Date.parse('2026-12-05T12:00:00Z')
    expect(formatAge('2026-12-05T11:59:57Z', now)).toBe('3 s ago')
    expect(formatAge('2026-12-05T11:55:00Z', now)).toBe('5 min ago')
    expect(formatAge(null, now)).toBe('—')
  })
})

describe('formatPriceToTick', () => {
  it('rounds raw mark prices to the tick size', () => {
    expect(formatPriceToTick('46460.57075073', '0.5')).toBe('46,460.5')
    expect(formatPriceToTick('46460.80', '0.5')).toBe('46,461.0')
    expect(formatPriceToTick('2650.456', '0.01')).toBe('2,650.46')
    expect(formatPriceToTick('2650.4', '1')).toBe('2,650')
  })

  it('keeps the exact digits when the tick size is unknown', () => {
    expect(formatPriceToTick('46460.57075073', undefined)).toBe('46,460.57075073')
    expect(formatPriceToTick(null, '0.5')).toBe('—')
  })

  it('counts tick decimals and formats floats', () => {
    expect(tickDecimals('0.50')).toBe(1)
    expect(tickDecimals('1')).toBe(0)
    expect(formatNumber(1234.567, 1)).toBe('1,234.6')
    expect(formatNumber(Number.NaN)).toBe('—')
  })
})

describe('formatDelay', () => {
  it('shows milliseconds under a second, then seconds', () => {
    expect(formatDelay(null)).toBe('—')
    expect(formatDelay(42.4)).toBe('42 ms')
    expect(formatDelay(1250)).toBe('1.3 s')
  })
})

describe('formatTimeLeft', () => {
  const now = Date.parse('2026-12-11T10:00:00Z')
  it('counts down to a future time and says now once it passed', () => {
    expect(formatTimeLeft('2026-12-11T10:00:30Z', now)).toBe('in 30 s')
    expect(formatTimeLeft('2026-12-11T10:25:00Z', now)).toBe('in 25 min')
    expect(formatTimeLeft('2026-12-11T11:30:00Z', now)).toBe('in 1 h 30 min')
    expect(formatTimeLeft('2026-12-11T09:59:00Z', now)).toBe('now')
  })
})

describe('formatWhen', () => {
  it('is short, and names the year only when it is another one', () => {
    const now = new Date(2026, 11, 22, 12).getTime()
    expect(formatWhen(new Date(2026, 11, 22, 13, 1).getTime(), now)).toBe('22 Dec, 13:01')
    expect(formatWhen(new Date(2025, 0, 3, 9, 5).getTime(), now)).toBe('3 Jan 2025, 09:05')
    expect(formatWhen('not a date', now)).toBe('—')
  })
})
