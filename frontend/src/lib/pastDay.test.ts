import { describe, expect, it } from 'vitest'
import type { PastDayTrade } from '../api/pastDayTypes'
import type { Bar } from './candles'
import { closedBars, dayMarkers, endKnown, momentsOf } from './pastDay'

const T0 = Date.parse('2026-12-30T03:45:00Z') / 1000
const iso = (minute: number) => new Date((T0 + minute * 60) * 1000).toISOString()
const at = (minute: number) => T0 + minute * 60
const CLOSES = at(375)

function trade(from: number, to: number | null, money: number): PastDayTrade {
  return {
    type: 'SCALP',
    strategy: 'Push with the day',
    side: 'BUY',
    reason: 'A push.',
    openedAt: iso(from),
    entry: 100,
    stop: 90,
    target: 120,
    closedAt: to == null ? null : iso(to),
    exit: 110,
    ended: to == null ? 'OPEN' : money > 0 ? 'TARGET' : 'STOP',
    money,
    risk: 100,
  }
}

const bars: Bar[] = Array.from({ length: 75 }, (_, i) => ({
  time: at(i * 5),
  open: 100,
  high: 101,
  low: 99,
  close: 100,
  volume: 0,
}))

describe('a past day at a moment', () => {
  const won = trade(10, 40, 50)
  const swing = trade(300, 2000, 200)

  it('hides the candle that had not closed', () => {
    expect(closedBars(bars, at(9))).toHaveLength(1)
    expect(closedBars(bars, at(10))).toHaveLength(2)
  })

  it('tells a later end only when the day is over', () => {
    expect(endKnown(swing, CLOSES - 1, CLOSES)).toBe(false)
    expect(endKnown(swing, CLOSES, CLOSES)).toBe(true)
  })

  it('marks an exit only after it happened', () => {
    const before = dayMarkers([won], closedBars(bars, at(39)), at(39), 'INR')
    expect(before.map((m) => m.text)).toEqual(['Scalp'])
    const after = dayMarkers([won], closedBars(bars, at(45)), at(45), 'INR')
    expect(after.map((m) => [m.time, m.text])).toEqual([
      [at(10), 'Scalp'],
      [at(35), '+₹50'],
    ])
  })

  it('tells what the AI said, did and could not do, in order', () => {
    const list = momentsOf(
      'AI',
      {
        trades: [won],
        missed: [{ at: iso(20), what: 'Scalp sell', why: 'Another trade was running.' }],
        notes: [],
      },
      'USD',
      [
        { at: iso(9), action: 'BUY', words: 'It rises.', waiting: [] },
        {
          at: iso(30),
          action: 'WAIT',
          words: null,
          waiting: [{ side: 'SELL', price: 25_100 }],
        },
      ],
    )
    expect(list.map((m) => m.title)).toEqual([
      'The AI wants to buy',
      'Scalp buy at 100',
      'Not taken: Scalp sell',
      'The AI waits to sell at 25,100',
      'Scalp buy closed',
    ])
    expect(list.at(-1)?.text).toBe('Target reached, +$50.00')
  })
})
