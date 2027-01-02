import { describe, expect, it } from 'vitest'
import type { Practice } from '../api/pastDayTypes'
import { lastDays, starsText, streakText, todaysRound } from './practice'

const PRACTICE: Practice = {
  today: '2027-01-05',
  streak: 2,
  best: 4,
  rounds: [
    {
      on: '2027-01-05',
      market: 'NIFTY50',
      day: '2026-12-30',
      stars: null,
      money: null,
      currency: null,
    },
    {
      on: '2027-01-04',
      market: 'SENSEX',
      day: '2026-12-29',
      stars: 2,
      money: 900,
      currency: 'INR',
    },
    {
      on: '2026-12-20',
      market: 'SENSEX',
      day: '2026-12-10',
      stars: 3,
      money: 900,
      currency: 'INR',
    },
  ],
}

describe('practice', () => {
  it('lays the last week out with today last', () => {
    const week = lastDays(PRACTICE)
    expect(week.map((d) => d.name).join(' ')).toBe('Wed Thu Fri Sat Sun Mon Tue')
    expect(week.map((d) => d.stars)).toEqual([null, null, null, null, null, 2, null])
    expect(todaysRound(PRACTICE)?.market).toBe('NIFTY50')
  })

  it('words the row of days', () => {
    expect(streakText(PRACTICE)).toBe('2 days in a row, your best is 4.')
    expect(streakText({ ...PRACTICE, streak: 1, best: 1 })).toBe(
      '1 day in a row, your best so far.',
    )
    expect(streakText({ ...PRACTICE, streak: 0 })).toBe('Your best is 4 days in a row.')
    expect(streakText({ ...PRACTICE, streak: 0, best: 0 })).toBe('Start a row of days today.')
    expect(starsText(2)).toBe('★★☆')
  })
})
