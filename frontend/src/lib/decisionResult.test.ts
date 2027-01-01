import { describe, expect, it } from 'vitest'
import type { DecisionSummary, DecisionTrade } from '../api/insightsTypes'
import { listResult, notTradedLine, ownTradeLine, paperLine } from './decisionResult'

/** Your closed trade: in at 96010, out at 96420.5. */
const CLOSED: DecisionTrade = {
  id: 45,
  status: 'CLOSED',
  contracts: 5,
  filledContracts: 5,
  entryPrice: '96010',
  exitPrice: '96420.5',
  fees: '0.40',
  pnl: '1.65',
  exitReason: 'TRAILING_STOP',
  note: null,
  closedAt: '2026-12-07T12:00:00Z',
}

/** The same idea stopped out on paper. */
const IDEA = {
  outcome: 'SIGNAL',
  signalStatus: 'STOPPED',
  resultUsd: '-49.80',
  paperExit: '95400',
} as DecisionSummary

/** Shows the price as it came. */
const price = (value: string | null | undefined) => value ?? '-'

describe('decisionResult', () => {
  it('names the closing price of your own trade with its result', () => {
    expect(ownTradeLine(CLOSED, price)).toEqual({
      text: 'Your trade: in at 96010, closed at 96420.5 · Trailing stop hit · won $1.65 after $0.40 fees',
      tone: 'gain',
    })
    expect(ownTradeLine({ ...CLOSED, exitPrice: null }, price).text).toContain(
      'closing price not known',
    )
  })

  it('shows no closing price while your trade runs or when it never got in', () => {
    const open = { ...CLOSED, status: 'OPEN', exitPrice: null, pnl: null } as const
    expect(ownTradeLine(open, price).text).toBe('Your trade: in at 96010 · Open')
    const unfilled = { ...open, status: 'EXPIRED', filledContracts: 0, entryPrice: null } as const
    expect(ownTradeLine(unfilled, price).text).toBe('Your order: Not filled')
  })

  it('lists your own trade when it got in, else the idea on paper', () => {
    const paper = 'On paper: closed at 95400 · Stop-loss hit · lost $49.80'
    expect(paperLine(IDEA, price)?.text).toBe(paper)
    expect(listResult(IDEA, price)?.text).toBe(paper)
    expect(listResult({ ...IDEA, trade: CLOSED }, price)?.text).toMatch(/^Your trade: /)
    const unfilled = { ...CLOSED, status: 'EXPIRED', filledContracts: 0 } as const
    expect(listResult({ ...IDEA, trade: unfilled }, price)?.text).toBe(paper)
    expect(listResult({ ...IDEA, signalStatus: null }, price)).toBeNull()
  })

  it('says why an idea was not traded', () => {
    const gold = { ...IDEA, symbol: 'XAUTUSD' }
    const blocked = (...vetoes: string[]) =>
      notTradedLine({ ...gold, check: { allowed: false, mode: 'EXCHANGE', vetoes } })
    expect(blocked('ALREADY_IN_TRADE')).toBe('Not traded: already in a gold trade')
    expect(blocked('ALREADY_IN_TRADE', 'LOW_SCORE')).toBe(
      'Not traded: already in a gold trade; the score was below your minimum',
    )
    expect(blocked('SOMETHING_NEW')).toBe('Not traded: a safety rule stopped it')
    const allowed = { allowed: true, vetoes: [] }
    expect(notTradedLine({ ...gold, check: { ...allowed, mode: 'PAPER' } })).toBe(
      'Not traded: practice only was on',
    )
    expect(notTradedLine({ ...gold, check: { ...allowed, mode: 'EXCHANGE' } })).toMatch(
      /no order was placed$/,
    )
    const unfilled = { ...CLOSED, status: 'EXPIRED', filledContracts: 0 } as const
    expect(notTradedLine({ ...gold, trade: unfilled })).toBe('Not traded: the order was not filled')
  })

  it('gives no reason for a traded, waiting, unrecorded or skipped idea', () => {
    expect(notTradedLine({ ...IDEA, trade: CLOSED })).toBeNull()
    const waiting = { ...CLOSED, status: 'WAITING_FOR_ENTRY', filledContracts: 0 } as const
    expect(notTradedLine({ ...IDEA, trade: waiting })).toBeNull()
    expect(notTradedLine(IDEA)).toBeNull()
    expect(notTradedLine({ ...IDEA, outcome: 'SKIPPED' })).toBeNull()
  })
})
