import { describe, expect, it } from 'vitest'
import type { Trade, TradePlan } from '../api/autopilotTypes'
import {
  contractsLine,
  finishedMoney,
  canClose,
  currentStop,
  finalTarget,
  newestFirst,
  planLine,
  runningCount,
  stepText,
  tradeHeadline,
  tradeResult,
  tradeTone,
} from './trades'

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
    plan: null,
    ...overrides,
  }
}

/** The manager's plan for a 4-contract trade, overridable per test. */
function plan(overrides: Partial<TradePlan> = {}): TradePlan {
  return {
    exitPlan: 'STANDARD',
    stage: 'INITIAL',
    stopNow: '95000',
    target1: '97000',
    openContracts: 4,
    partialContracts: 0,
    target1HitAt: null,
    timeStopAt: '2026-12-09T16:00:00Z',
    exitReason: null,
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

  it('names no closing time when the trade has no time limit', () => {
    const now = Date.parse('2026-12-09T11:00:00Z')
    const open = (p: Partial<TradePlan>) => trade({ status: 'OPEN', plan: plan(p) })
    expect(planLine(open({ timeStopAt: null }), now)).toMatch(
      /^Next: at 97,000(\.00)? the app takes 2 of 4 contracts off and moves the stop to break-even\.$/,
    )
    expect(planLine(open({ timeStopAt: null, exitPlan: 'FIXED' }), now)).toBe(
      'This trade has one target and closes in full there. The stop stays as placed. No time limit: only the stop or take-profit closes it.',
    )
  })

  it('says what the trade manager does next', () => {
    const now = Date.parse('2026-12-09T11:00:00Z')
    const open = (p: Partial<TradePlan>) => trade({ status: 'OPEN', plan: plan(p) })
    expect(planLine(open({}), now)).toMatch(
      /^Next: at 97,000(\.00)? the app takes 2 of 4 contracts off and moves the stop to break-even\. If .* is not reached by .*, it closes the trade\.$/,
    )
    expect(planLine(open({ openContracts: 1 }), now)).toContain(
      'the app moves the stop to break-even',
    )
    expect(
      planLine(open({ stage: 'BREAK_EVEN', stopNow: '96096', partialContracts: 2 }), now),
    ).toMatch(/^2 contracts taken off at target 1\. The stop is at the entry price plus fees/)
    expect(planLine(open({ stage: 'TRAILING', stopNow: '97200' }), now)).toContain(
      'it is at 97,200',
    )
    expect(planLine(open({ stage: 'EXITING', exitReason: 'MANUAL' }), now)).toBe(
      'Closing at market: you asked to close it. Delta confirms within about 20 seconds.',
    )
    expect(planLine(trade({ plan: plan() }), now)).toBeNull()
  })

  it("words an adopted strategy's fixed exits", () => {
    const now = Date.parse('2026-12-09T12:00:00Z')
    const open = (p: Partial<TradePlan>) => trade({ status: 'OPEN', plan: plan(p) })
    expect(planLine(open({ exitPlan: 'FIXED' }), now)).toMatch(
      /^This trade has one target and closes in full there\. The stop stays as placed\. The strategy closes the trade at .* if the stop or take-profit has not been hit by then\.$/,
    )
    expect(planLine(open({ exitPlan: 'FIXED_BREAK_EVEN' }), now)).toMatch(
      /^Next: at 97,000(\.00)? the stop moves to the entry price\./,
    )
    expect(
      planLine(open({ exitPlan: 'FIXED_BREAK_EVEN', stage: 'BREAK_EVEN', stopNow: '96000' }), now),
    ).toMatch(/^The stop is at the entry price \(96,000(\.00)?\)\./)
    expect(
      planLine(open({ exitPlan: 'FIXED', stage: 'EXITING', exitReason: 'TIME_STOP' }), now),
    ).toMatch(/^Closing at market/)
  })

  it('shows the stop on Delta now and when Close applies', () => {
    expect(currentStop(trade())).toBe('95000')
    expect(currentStop(trade({ status: 'OPEN', plan: plan({ stopNow: '96096' }) }))).toBe('96096')
    expect(currentStop(trade({ status: 'CLOSED', plan: plan({ stopNow: '96096' }) }))).toBe('95000')
    expect(canClose(trade())).toBe(true)
    expect(canClose(trade({ status: 'OPEN', plan: plan() }))).toBe(true)
    expect(canClose(trade({ status: 'OPEN', plan: plan({ stage: 'EXITING' }) }))).toBe(false)
    expect(canClose(trade({ status: 'CLOSED' }))).toBe(false)
  })

  it('names the new exit reasons and steps', () => {
    expect(
      tradeResult(trade({ status: 'CLOSED', exitReason: 'TRAILING_STOP', pnl: '58.9' })).text,
    ).toBe('Trailing stop hit · won $58.90')
    expect(stepText('STOP_MOVED', 'Stop moved to break-even: 95000 to 96096.')).toBe(
      'Stop moved to break-even: 95000 to 96096.',
    )
    expect(stepText('PARTIAL_EXIT', 'Took 2 of 4 contracts off at 97010; 2 stay open.')).toBe(
      'Target 1: Took 2 of 4 contracts off at 97010; 2 stay open.',
    )
  })
})

describe('fills and finished money (U04)', () => {
  it('says when an entry is only partly filled', () => {
    expect(contractsLine(trade({ contracts: 5, filledContracts: 3 }))).toBe(
      '3 of 5 contracts filled',
    )
    expect(contractsLine(trade({ contracts: 5, filledContracts: 5 }))).toBe('5 contracts')
    expect(contractsLine(trade({ contracts: 1, filledContracts: 0 }))).toBe('1 contract')
  })

  it('never shows an unconfirmed close as zero and keeps no-fill apart', () => {
    expect(finishedMoney(trade({ status: 'CLOSED', pnl: null }))).toEqual({
      text: 'Unknown',
      value: null,
    })
    expect(finishedMoney(trade({ status: 'EXPIRED', pnl: null, filledContracts: 0 })).text).toBe(
      'No fill',
    )
    expect(finishedMoney(trade({ status: 'CANCELLED', pnl: null, filledContracts: 2 })).text).toBe(
      'Unknown',
    )
    expect(finishedMoney(trade({ status: 'CLOSED', pnl: '-12.5' })).value).toBe(-12.5)
  })
})

describe('a scalp that runs on as a swing', () => {
  /** An open trade whose last part became a swing. */
  const runner = trade({
    status: 'OPEN',
    plan: {
      exitPlan: 'STANDARD',
      stage: 'SECURED',
      stopNow: '96100',
      target1: '96500',
      openContracts: 6,
      partialContracts: 19,
      target1HitAt: '2026-12-09T10:20:00Z',
      timeStopAt: null,
      exitReason: null,
      runnerSince: '2026-12-09T10:40:00Z',
      runnerTarget: '101500',
    },
  })

  it('says why it stays open, where the stop is and the new target', () => {
    expect(planLine(runner)).toMatch(/Running on as a swing.*96,100.*Final target: 101,500/)
  })

  it('shows the swing target instead of the one it started with', () => {
    expect(finalTarget(runner)).toBe('101500')
    expect(finalTarget(trade())).toBe('99000')
  })
})

describe('finished trades', () => {
  it('lists them by the time they ended, not by their number', () => {
    const early = trade({ id: 86, closedAt: '2026-12-29T13:08:00Z' })
    const late = trade({ id: 85, closedAt: '2026-12-29T15:00:00Z' })
    const unfilled = trade({ id: 84, closedAt: null, createdAt: '2026-12-29T14:00:00Z' })
    expect(newestFirst([early, late, unfilled]).map((t) => t.id)).toEqual([85, 84, 86])
  })

  it('makes a stored step readable without touching percentages', () => {
    expect(
      stepText(
        'SENT',
        'Buy 1 contracts at 48986.01331735, stop 48689.9 (0.375% risk of 171.31180957)',
      ),
    ).toBe('Sent to Delta: Buy 1 contract at 48986.01, stop 48689.9 (0.375% risk of 171.31)')
    expect(stepText('CLOSED', 'Closed (EARLY_EXIT) at 49041.5.')).toBe(
      'Closed (early: the AI turned the other way) at 49041.5.',
    )
    expect(stepText('CLOSED', 'Closed (NEW_CODE) at 5.')).toBe('Closed (NEW_CODE) at 5.')
    expect(stepText('SENT', '11 contracts')).toBe('Sent to Delta: 11 contracts')
  })
})
