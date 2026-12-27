import { describe, expect, it } from 'vitest'
import type { RobustnessReport, Verdict } from '../api/researchTypes'
import { beatsLuck, luckMessage } from './luck'

/** A result whose luck check passed, failed, or (null) was never made. */
function item(verdict: Verdict, passed: boolean | null) {
  const checks = passed === null ? [] : [{ code: 'BEATS_LUCK' as const, passed, detail: '' }]
  return { verdict, robustness: { checks } as unknown as RobustnessReport }
}

describe('luck', () => {
  it('reads the check, and knows when an older search has none', () => {
    expect(beatsLuck(item('HELD_UP', true))).toBe(true)
    expect(beatsLuck(item('PROMISING', false))).toBe(false)
    expect(beatsLuck(item('HELD_UP', null))).toBeNull()
    expect(beatsLuck({ verdict: 'HELD_UP' })).toBeNull()
  })

  it('says so when nothing found beats luck', () => {
    expect(luckMessage([item('PROMISING', false), item('FAILED', false)])).toBe('NONE_BEATS_LUCK')
    expect(luckMessage([item('HELD_UP', true), item('PROMISING', false)])).toBeNull()
  })

  it('asks for a new search only when an older one shows passes', () => {
    expect(luckMessage([item('HELD_UP', null)])).toBe('SEARCH_AGAIN')
    expect(luckMessage([item('PROMISING', null)])).toBeNull()
    expect(luckMessage([])).toBeNull()
  })
})
