import { describe, expect, it } from 'vitest'
import type { IndexSuggestion } from '../api/indexesTypes'
import { openPoints, paperRecord, rupees, signedRupees, tradingDay } from './indexes'

/** A running sell with some fields changed. */
function sell(changes: Partial<IndexSuggestion> = {}): IndexSuggestion {
  return {
    id: 1,
    market: 'NIFTY50',
    signalDay: '2027-01-04',
    side: 'SELL',
    state: 'RUNNING',
    stopPoints: 270,
    targetPoints: 540,
    lotSize: 65,
    entryDay: '2027-01-05',
    entry: 25000,
    stop: 25270,
    target: 24460,
    exitDay: null,
    exit: null,
    netPoints: null,
    ...changes,
  }
}

describe('indexes', () => {
  it('writes rupees in Indian groups', () => {
    expect(rupees(1642907.5)).toBe('₹16,42,908')
    expect(signedRupees(-17516)).toBe('−₹17,516')
  })

  it('names the Indian trading day in every time zone', () => {
    expect(tradingDay('2027-01-04')).toBe('4 Jan 2027')
  })

  it('counts a falling price as a gain for a sell, only while it runs', () => {
    expect(openPoints(sell(), 24900)).toBe(100)
    expect(openPoints(sell({ state: 'WAITING', entry: null }), 24900)).toBeNull()
  })

  it('adds up ended suggestions with the lot size of their time', () => {
    expect(paperRecord([sell()])).toBeNull()
    expect(
      paperRecord([
        sell(),
        sell({ state: 'TARGET', netPoints: 520 }),
        sell({ state: 'STOPPED', netPoints: -900, lotSize: 25 }),
      ]),
    ).toEqual({ ended: 2, won: 1, rupees: 520 * 65 - 900 * 25 })
  })
})
