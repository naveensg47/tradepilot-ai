import { describe, expect, it } from 'vitest'
import type { Trade } from '../api/autopilotTypes'
import { runningCount, stepText, tradeHeadline, tradeResult, tradeTone } from './trades'

/** A long BTC trade, overridable per test. */
function trade(overrides: Partial<Trade> = {}): Trade {
  return {
    id: 1,
    decisionId: 9,
    symbol: 'BTCUSD',
    direction: 'LONG',
    status: 'WAITING_FOR_ENTRY',
    contracts: 25,
    filledContracts: 0,
    plannedEntry: '96000',
    stopPrice: '95000',
    takeProfitPrice: '99000',
    entryPrice: null,
    exitPrice: null,
    fees: null,
    pnl: null,
    riskPct: '0.5',
    riskAmount: '25',
    exitReason: null,
    note: 'Waiting for the price to reach the entry.',
    createdAt: '2026-12-09T10:00:00Z',
    entryExpiresAt: '2026-12-09T12:00:00Z',
    openedAt: null,
    closedAt: null,
    ...overrides,
  }
}

describe('trades', () => {
  it('names the trade in plain words', () => {
    expect(tradeHeadline(trade())).toBe('Buy Bitcoin · 25 contracts')
    expect(tradeHeadline(trade({ direction: 'SHORT', filledContracts: 1 }))).toBe(
      'Sell Bitcoin · 1 contract',
    )
  })

  it('shows the note while the trade runs', () => {
    expect(tradeResult(trade()).text).toBe('Waiting for the price to reach the entry.')
    expect(tradeResult(trade({ status: 'OPEN', note: null })).text).toBe('Open')
  })

  it('shows the money after fees once closed', () => {
    const lost = tradeResult(
      trade({ status: 'CLOSED', exitReason: 'STOP_LOSS', pnl: '-25.75', fees: '0.50' }),
    )
    expect(lost).toEqual({ text: 'Stop-loss hit · lost $25.75 after $0.50 fees', tone: 'loss' })
    const won = tradeResult(trade({ status: 'CLOSED', exitReason: 'TAKE_PROFIT', pnl: '74.5' }))
    expect(won).toEqual({ text: 'Take-profit hit · won $74.50', tone: 'gain' })
  })

  it('colours by status', () => {
    expect(tradeTone('OPEN')).toBe('ok')
    expect(tradeTone('UNCONFIRMED')).toBe('wait')
    expect(tradeTone('REJECTED')).toBe('stop')
    expect(tradeTone('CLOSED')).toBe('done')
  })

  it('counts running trades', () => {
    expect(runningCount([trade(), trade({ status: 'CLOSED' }), trade({ status: 'OPEN' })])).toBe(2)
  })

  it('does not repeat the step label when the detail already starts with it', () => {
    expect(stepText('FILLED', 'Entry filled: 2 contracts at 2650')).toBe(
      'Entry filled: 2 contracts at 2650',
    )
    expect(stepText('SENT', 'cid tp-7')).toBe('Sent to Delta: cid tp-7')
    expect(stepText('SENT', '')).toBe('Sent to Delta')
  })
})
