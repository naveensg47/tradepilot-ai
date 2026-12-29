import { describe, expect, it } from 'vitest'
import type { Trade } from '../api/autopilotTypes'
import {
  closedPoints,
  closedSummary,
  formatSignedUsd,
  livePnl,
  moneyTone,
  wonCount,
  wonShare,
} from './money'

const open = {
  id: 1,
  symbol: 'XAUTUSD',
  direction: 'LONG',
  status: 'OPEN',
  contracts: 10,
  filledContracts: 10,
  entryPrice: '3700.0',
  plan: null,
} as unknown as Trade

describe('money', () => {
  it('signs dollars and picks one colour rule', () => {
    expect(formatSignedUsd(46.2)).toBe('+$46.20')
    expect(formatSignedUsd(-12)).toBe('−$12.00')
    expect(formatSignedUsd(0)).toBe('$0.00')
    expect(formatSignedUsd(null)).toBe('–')
    expect(moneyTone(5)).toBe('text-emerald-300')
    expect(moneyTone(-5)).toBe('text-rose-300')
    expect(moneyTone(0)).toBe('text-slate-300')
  })

  it('measures an open trade at the live price in points and dollars', () => {
    expect(livePnl(open, 3712, '0.01')).toEqual({ points: 12, usd: 1.2 })
    const short = { ...open, direction: 'SHORT' } as Trade
    expect(livePnl(short, 3712, '0.01')?.points).toBe(-12)
    expect(livePnl(open, 3712, undefined)).toEqual({ points: 12, usd: null })
    expect(livePnl({ ...open, status: 'CLOSED' } as Trade, 3712, '0.01')).toBeNull()
  })
})

describe('closed trades', () => {
  const closed = (pnl: string, fees: string, exit: string) =>
    ({ ...open, status: 'CLOSED', pnl, fees, exitPrice: exit }) as Trade

  it('adds money after fees and counts wins and losses', () => {
    const s = closedSummary([closed('11.6', '0.4', '3712'), closed('-25.3', '0.3', '3690'), open])
    expect(s).toMatchObject({ count: 2, wins: 1, losses: 1 })
    expect(s.net).toBeCloseTo(-13.7)
    expect(s.fees).toBeCloseTo(0.7)
  })

  it('gives points in the trade’s favour', () => {
    expect(closedPoints(closed('1', '0', '3712'))).toBe(12)
    expect(closedPoints({ ...closed('1', '0', '3712'), direction: 'SHORT' } as Trade)).toBe(-12)
    expect(closedPoints(open)).toBeNull()
  })
})

describe('wonShare and wonCount (ADR-0164)', () => {
  it('give the share as a whole percentage, with the count behind it', () => {
    expect(wonShare({ count: 17, wins: 9 })).toBe('53%')
    expect(wonCount({ count: 17, wins: 9 })).toBe('9 of 17 trades')
    expect(wonCount({ count: 1, wins: 0 })).toBe('0 of 1 trade')
  })

  it('make up no percentage without trades', () => {
    expect(wonShare({ count: 0, wins: 0 })).toBe('–')
    expect(wonCount({ count: 0, wins: 0 })).toBe('none closed yet')
  })
})
