import { describe, expect, it } from 'vitest'
import { formatAge, formatCompact, formatPrice, formatSpread } from './format'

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
