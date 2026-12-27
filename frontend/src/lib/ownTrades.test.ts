import { describe, expect, it } from 'vitest'
import { OWN_TRADES } from '../test/ownTrades.fixture'
import {
  breakEvenWinPct,
  cautions,
  groupLabel,
  habitText,
  quietHabitLine,
  resultLine,
  runningResult,
} from './ownTrades'

const [quickReturn, fees, noStop, liquidated] = OWN_TRADES.habits
const { totals } = OWN_TRADES

describe('ownTrades', () => {
  it('says what was lost on price and on fees', () => {
    expect(resultLine(totals)).toBe(
      'after all costs, over 3 trades. You lost $40.00 on price and paid $12.00 in fees.',
    )
    expect(resultLine({ ...totals, gross: 5, trades: 1 })).toContain('1 trade. You made $5.00')
  })

  it('works out how often one must win at these sizes', () => {
    expect(breakEvenWinPct(totals)).toBeCloseTo(64.29, 1)
    expect(breakEvenWinPct({ ...totals, averageWin: null })).toBeNull()
  })

  it('compares a habit with the other trades and admits chance', () => {
    const text = habitText(quickReturn, totals)
    expect(text.costLabel).toBe('lost on 6 trades')
    expect(text.fact).toContain('Average −$10.00 each. Your other trades averaged +$4.00.')
    expect(text.fact).toContain('could also be chance')
    expect(habitText({ ...quickReturn, couldBeChance: false }, totals).fact).not.toContain('chance')
  })

  it('explains fees and large losses in their own words', () => {
    expect(habitText(fees, totals).fact).toBe(
      'That is $4.00 per trade. A typical trade paid 0.8% of your balance, whether it won or lost.',
    )
    const losses = habitText(
      { ...fees, key: 'BIG_LOSSES', average: -36, averageOthers: 20 },
      totals,
    )
    expect(losses.fact).toContain('need to win 64% of your trades. You won 33%.')
  })

  it('never calls an unchecked habit fine', () => {
    expect(quietHabitLine(noStop)).toBe('Add Order History to check this.')
    expect(quietHabitLine(liquidated)).toBe('Never happened.')
    expect(quietHabitLine({ ...liquidated, finding: 'TOO_FEW', trades: 2 })).toContain('too few')
  })

  it('names groups', () => {
    expect(groupLabel('HOUR', 'H20')).toBe('20:00 to 00:00')
    expect(groupLabel('WEEKDAY', 'D7')).toBe('Sunday')
    expect(groupLabel('HELD', 'M9999')).toBe('Longer than a day')
    expect(groupLabel('MARKET', 'BTCUSD')).toBe('BTCUSD')
  })

  it('adds results up in the order the trades ended', () => {
    expect(runningResult(OWN_TRADES.trades).map((p) => p.cumulativePnl)).toEqual([-38, -72, -52])
  })

  it('warns when the numbers cannot be trusted', () => {
    expect(cautions(OWN_TRADES)).toEqual([])
    const lines = cautions({
      ...OWN_TRADES,
      accountDifference: -90,
      stillOpen: ['XAUTUSD'],
      skipped: ['BTC_INR'],
    })
    expect(lines[0]).toContain('differ from your account by $90.00')
    expect(lines).toHaveLength(3)
  })
})
