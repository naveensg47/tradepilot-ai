import { describe, expect, it } from 'vitest'
import { blockKind, blockLabel } from './vetoes'

describe('block kinds (U05)', () => {
  it('keeps data problems, stops and limits apart', () => {
    expect(blockKind('NO_LIVE_PRICE')).toBe('DATA')
    expect(blockKind('STALE_DECISION')).toBe('DATA')
    expect(blockKind('EXCHANGE_NOT_VERIFIED')).toBe('DATA')
    expect(blockKind('LOCKED_FOR_DAY')).toBe('STOPPED')
    expect(blockKind('MAX_OPEN_POSITIONS')).toBe('LIMIT')
    expect(blockKind('SHARED_RISK')).toBe('LIMIT')
  })

  it('names a data problem first when several apply', () => {
    expect(blockLabel(['LOW_SCORE', 'NO_LIVE_PRICE'])).toBe('Blocked: data problem')
    expect(blockLabel(['LOW_SCORE', 'KILLED'])).toBe('Blocked: trading stopped')
    expect(blockLabel(['LOW_SCORE'])).toBe('Blocked by your limits')
  })
})
