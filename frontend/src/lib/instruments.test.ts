import { describe, expect, it } from 'vitest'
import { instrumentName } from './instruments'

describe('instrumentName', () => {
  it('names the v1 instruments', () => {
    expect(instrumentName('BTCUSD')).toBe('Bitcoin')
    expect(instrumentName('xautusd')).toBe('Gold (Tether Gold)')
  })

  it('returns null for symbols it does not know', () => {
    expect(instrumentName('SOLUSD')).toBeNull()
  })
})
