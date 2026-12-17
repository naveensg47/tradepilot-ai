import { describe, expect, it } from 'vitest'
import type { BaselineScore } from '../api/reportsTypes'
import { scoreLine, seconds, signedR } from './aiBaseline'

const score = (over: Partial<BaselineScore>): BaselineScore => ({
  setups: 3,
  scored: 3,
  wins: 2,
  losses: 1,
  totalR: 3,
  averageR: 1,
  unscored: 0,
  ...over,
})

describe('AI vs baseline helpers', () => {
  it('signs R and shows a dash when nothing is scored', () => {
    expect(signedR(score({ totalR: 3.5 }))).toBe('+3.5R')
    expect(signedR(score({ totalR: -1 }))).toBe('−1R')
    expect(signedR(score({ scored: 0, totalR: 0 }))).toBe('–')
  })

  it('says how many are not finished', () => {
    expect(scoreLine(score({ unscored: 1 }))).toBe('2 won, 1 lost of 3 scored (1 not finished)')
    expect(scoreLine(score({}))).toBe('2 won, 1 lost of 3 scored')
  })

  it('formats seconds', () => {
    expect(seconds(2400)).toBe('2.4 s')
  })
})
