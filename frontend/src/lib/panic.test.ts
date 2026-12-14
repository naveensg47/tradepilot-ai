import { describe, expect, it } from 'vitest'
import type { ExchangePosition } from '../api/autopilotTypes'
import { formatPoints, panicQuestion, pointsInFavour } from './panic'

const long: ExchangePosition = {
  symbol: 'XAUTUSD',
  side: 'LONG',
  contracts: 3,
  entryPrice: '2650.5',
}

describe('pointsInFavour', () => {
  it('counts a rise as a gain for a long and a loss for a short', () => {
    expect(pointsInFavour(long, '2655')).toBe(4.5)
    expect(pointsInFavour({ ...long, side: 'SHORT' }, '2655')).toBe(-4.5)
  })

  it('is unknown without an entry or a price', () => {
    expect(pointsInFavour({ ...long, entryPrice: null }, '2655')).toBeNull()
    expect(pointsInFavour(long, null)).toBeNull()
  })
})

describe('formatPoints', () => {
  it('signs and rounds', () => {
    expect(formatPoints(4.5)).toBe('+4.5 pts')
    expect(formatPoints(-1200.456)).toBe('−1,200.46 pts')
    expect(formatPoints(0)).toBe('0 pts')
    expect(formatPoints(null)).toBe('–')
  })
})

describe('panicQuestion', () => {
  it('names only what is there', () => {
    expect(panicQuestion(2, 3)).toBe('Close 2 trades, cancel 3 orders and stop the autopilot?')
    expect(panicQuestion(1, 0)).toBe('Close 1 trade and stop the autopilot?')
    expect(panicQuestion(0, 0)).toBe('Stop the autopilot?')
  })
})
