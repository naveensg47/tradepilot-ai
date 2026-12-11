import { describe, expect, it } from 'vitest'
import type { Trade, TradePlan } from '../api/autopilotTypes'
import { liveTradeLevels, liveTradeNotes, liveTradeOn, liveTradeZone, noteText } from './liveTrade'

/** An open long BTC trade, overridable per test. */
function trade(overrides: Partial<Trade> = {}): Trade {
  return {
    id: 1,
    decisionId: 9,
    symbol: 'BTCUSD',
    direction: 'LONG',
    status: 'OPEN',
    contracts: 10,
    filledContracts: 10,
    plannedEntry: '96000',
    stopPrice: '95800',
    takeProfitPrice: '96400',
    entryPrice: '96010',
    exitPrice: null,
    fees: null,
    pnl: null,
    riskPct: '0.5',
    riskAmount: '20',
    exitReason: null,
    note: null,
    createdAt: '2026-12-11T10:00:00Z',
    entryExpiresAt: '2026-12-11T10:15:00Z',
    openedAt: '2026-12-11T10:02:00Z',
    closedAt: null,
    plan: plan(),
    ...overrides,
  }
}

/** The trade manager's plan before target 1. */
function plan(overrides: Partial<TradePlan> = {}): TradePlan {
  return {
    exitPlan: 'STANDARD',
    stage: 'INITIAL',
    stopNow: '95800',
    target1: '96200',
    openContracts: 10,
    partialContracts: 0,
    target1HitAt: null,
    timeStopAt: '2026-12-11T11:00:00Z',
    exitReason: null,
    ...overrides,
  }
}

describe('liveTradeOn', () => {
  it('picks the newest waiting or open trade of the instrument', () => {
    const closed = trade({ id: 1, status: 'CLOSED', createdAt: '2026-12-11T11:00:00Z' })
    const older = trade({ id: 2, createdAt: '2026-12-11T09:00:00Z' })
    const newer = trade({ id: 3, status: 'WAITING_FOR_ENTRY', createdAt: '2026-12-11T10:00:00Z' })
    const gold = trade({ id: 4, symbol: 'XAUTUSD', createdAt: '2026-12-11T12:00:00Z' })

    expect(liveTradeOn([closed, older, newer, gold], 'BTCUSD')?.id).toBe(3)
    expect(liveTradeOn([closed], 'BTCUSD')).toBeUndefined()
  })
})

describe('liveTradeLevels', () => {
  it('draws entry, stop, target 1 and take-profit before target 1', () => {
    expect(liveTradeLevels(trade())).toEqual([
      { price: 96010, title: 'Your entry', kind: 'entry' },
      { price: 95800, title: 'Stop-loss', kind: 'stop' },
      { price: 96200, title: 'Target 1', kind: 'target' },
      { price: 96400, title: 'Take-profit', kind: 'target' },
    ])
  })

  it('moves the stop line to break-even and drops target 1 once it is hit', () => {
    const t = trade({
      plan: plan({ stage: 'BREAK_EVEN', stopNow: '96020', target1HitAt: '2026-12-11T10:20:00Z' }),
    })

    expect(liveTradeLevels(t)).toEqual([
      { price: 96010, title: 'Your entry', kind: 'entry' },
      { price: 96020, title: 'Stop (break-even)', kind: 'stop' },
      { price: 96400, title: 'Take-profit', kind: 'target' },
    ])
  })

  it('draws target 2 until it is hit, then shows the stop locked in profit', () => {
    const before = trade({ plan: plan({ target2: '96300' }) })
    expect(liveTradeLevels(before).map((l) => l.title)).toEqual([
      'Your entry',
      'Stop-loss',
      'Target 1',
      'Target 2',
      'Take-profit',
    ])
    const secured = trade({
      plan: plan({
        stage: 'SECURED',
        stopNow: '96150',
        target1HitAt: '2026-12-11T10:20:00Z',
        target2: '96300',
        target2HitAt: '2026-12-11T10:40:00Z',
      }),
    })
    expect(liveTradeLevels(secured)).toEqual([
      { price: 96010, title: 'Your entry', kind: 'entry' },
      { price: 96150, title: 'Stop (profit locked)', kind: 'stop' },
      { price: 96400, title: 'Take-profit', kind: 'target' },
    ])
  })

  it('shows the planned entry and the placed stop while the entry waits', () => {
    const t = trade({ status: 'WAITING_FOR_ENTRY', entryPrice: null, plan: null })

    expect(liveTradeLevels(t).slice(0, 2)).toEqual([
      { price: 96000, title: 'Entry (waiting)', kind: 'entry' },
      { price: 95800, title: 'Stop-loss', kind: 'stop' },
    ])
  })
})

describe('liveTradeZone', () => {
  it('shades the risk left between the entry and the stop', () => {
    expect(liveTradeZone(trade(), '5m')).toEqual({
      from: Date.parse('2026-12-11T10:00:00Z') / 1000,
      entry: 96010,
      stop: 95800,
      target1: 96200,
      lastTarget: 96400,
    })
  })

  it('has no red box once the stop is past the entry', () => {
    const t = trade({ plan: plan({ stage: 'TRAILING', stopNow: '96150' }) })

    expect(liveTradeZone(t, '5m').stop).toBe(96010)
  })
})

describe('liveTradeNotes', () => {
  it('turns the trade manager steps into one short note per candle', () => {
    const notes = liveTradeNotes(
      [
        { type: 'SENT', detail: 'Bracket order sent.', at: '2026-12-11T10:00:01Z' },
        { type: 'FILLED', detail: 'Filled 10.', at: '2026-12-11T10:02:00Z' },
        {
          type: 'PARTIAL_EXIT',
          detail: 'Target 1: took 5 of 10 contracts off at 96200; 5 stay open.',
          at: '2026-12-11T10:21:00Z',
        },
        {
          type: 'STOP_MOVED',
          detail: 'Stop moved to break-even: 95800 to 96020.',
          at: '2026-12-11T10:21:30Z',
        },
      ],
      '5m',
    )

    expect(notes).toEqual([
      { time: Date.parse('2026-12-11T10:00:00Z') / 1000, kind: 'note', text: 'Entry filled' },
      {
        time: Date.parse('2026-12-11T10:20:00Z') / 1000,
        kind: 'note',
        text: 'Target 1 hit, part taken off · Stop to break-even',
      },
    ])
  })

  it('words a trailing move and a strategy move to the entry', () => {
    expect(noteText({ type: 'STOP_MOVED', detail: 'Trailing stop moved: 1 to 2.', at: '' })).toBe(
      'Stop trailed',
    )
    expect(
      noteText({
        type: 'STOP_MOVED',
        detail: 'Strategy moved the stop to the entry: 1 to 2.',
        at: '',
      }),
    ).toBe('Stop to entry')
  })
})
