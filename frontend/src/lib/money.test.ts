import { describe, expect, it } from 'vitest'
import type { Trade } from '../api/autopilotTypes'
import { formatSignedUsd, livePnl, moneyTone } from './money'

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
