import { describe, expect, it } from 'vitest'
import type { Trade, TradePlan } from '../api/autopilotTypes'
import {
  liveResultText,
  liveTradeLevels,
  liveTradeName,
  liveTradeNotes,
  liveTradesLevels,
  liveTradesOn,
  liveTradeZone,
  mainTrade,
  noteText,
} from './liveTrade'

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

describe('running trades', () => {
  const closed = trade({ id: 1, status: 'CLOSED', createdAt: '2026-12-11T11:00:00Z' })
  const open = trade({ id: 2, tradeType: 'SWING', createdAt: '2026-12-11T09:00:00Z' })
  const waiting = trade({
    id: 3,
    status: 'WAITING_FOR_ENTRY',
    direction: 'SHORT',
    createdAt: '2026-12-11T10:00:00Z',
  })
  const gold = trade({ id: 4, symbol: 'XAUTUSD', createdAt: '2026-12-11T12:00:00Z' })

  it('are the waiting and open ones of the instrument, newest first', () => {
    expect(liveTradesOn([closed, open, waiting, gold], 'BTCUSD').map((t) => t.id)).toEqual([3, 2])
    expect(liveTradesOn([closed], 'BTCUSD')).toEqual([])
  })

  it('shade the open trade before a newer one that still waits', () => {
    expect(mainTrade([waiting, open])?.id).toBe(2)
    expect(mainTrade([waiting])?.id).toBe(3)
    expect(mainTrade([])).toBeUndefined()
  })

  it('are named by side, type and number', () => {
    expect(liveTradeName(open, true)).toBe('Buy · Swing #2')
    expect(liveTradeName(waiting, false)).toBe('Sell')
    expect(liveTradeLevels(waiting)[0].title).toBe('Entry (sell, waiting)')
  })

  it('show the result now, and never a made-up zero', () => {
    expect(liveResultText(open, { points: 84, usd: 4.2 })).toBe('+$4.20 (+84 pts)')
    expect(liveResultText(open, { points: -84, usd: null })).toMatch(/84 pts$/)
    expect(liveResultText(open, null)).toBe('No live price')
    expect(liveResultText(waiting, null)).toBe('Waiting for entry')
  })
})

describe('liveTradeLevels', () => {
  it('draws entry, SL, TP1 and TP3 before target 1', () => {
    expect(liveTradeLevels(trade())).toEqual([
      { price: 96010, title: 'Entry (buy)', kind: 'entry' },
      { price: 95800, title: 'SL', kind: 'stop' },
      { price: 96200, title: 'TP1', kind: 'target' },
      { price: 96400, title: 'TP3', kind: 'target' },
    ])
  })

  it('draws one line named Target for a trade with a single target', () => {
    const t = trade({ plan: plan({ exitPlan: 'RANGE_TRIAL', target1: '96400' }) })
    expect(liveTradeLevels(t).map((l) => l.title)).toEqual(['Entry (buy)', 'SL', 'Target'])
  })

  it('moves the stop line to break-even and drops target 1 once it is hit', () => {
    const t = trade({
      plan: plan({ stage: 'BREAK_EVEN', stopNow: '96020', target1HitAt: '2026-12-11T10:20:00Z' }),
    })

    expect(liveTradeLevels(t)).toEqual([
      { price: 96010, title: 'Entry (buy)', kind: 'entry' },
      { price: 96020, title: 'SL (break-even)', kind: 'stop' },
      { price: 96400, title: 'TP3', kind: 'target' },
    ])
  })

  it('draws target 2 until it is hit, then shows the stop locked in profit', () => {
    const before = trade({ plan: plan({ target2: '96300' }) })
    expect(liveTradeLevels(before).map((l) => l.title)).toEqual([
      'Entry (buy)',
      'SL',
      'TP1',
      'TP2',
      'TP3',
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
      { price: 96010, title: 'Entry (buy)', kind: 'entry' },
      { price: 96150, title: 'SL (profit locked)', kind: 'stop' },
      { price: 96400, title: 'TP3', kind: 'target' },
    ])
  })

  it('shows the planned entry and the placed stop while the entry waits', () => {
    const t = trade({ status: 'WAITING_FOR_ENTRY', entryPrice: null, plan: null })

    expect(liveTradeLevels(t).slice(0, 2)).toEqual([
      { price: 96000, title: 'Entry (buy, waiting)', kind: 'entry' },
      { price: 95800, title: 'SL', kind: 'stop' },
    ])
  })
})

describe('trade types on the chart (ADR-0114)', () => {
  it('names every line with the trade type and explains the type on hover', () => {
    const swing = trade({ tradeType: 'SWING', plan: plan({ target2: '96300' }) })

    const levels = liveTradeLevels(swing)

    expect(levels.map((l) => l.title)).toEqual([
      'Swing Entry (buy)',
      'Swing SL',
      'Swing TP1',
      'Swing TP2',
      'Swing TP3',
    ])
    expect(levels[0].note).toContain('1-hour chart')
  })

  it('shows the planned TP1, TP2 and TP3 while the entry still waits', () => {
    const waiting = trade({
      status: 'WAITING_FOR_ENTRY',
      entryPrice: null,
      plan: null,
      tradeType: 'INTRADAY',
      target1: '96200',
      target2: '96300',
      target3: '96400',
    })

    expect(liveTradeLevels(waiting)).toEqual([
      expect.objectContaining({ price: 96000, title: 'Intraday Entry (buy, waiting)' }),
      expect.objectContaining({ price: 95800, title: 'Intraday SL' }),
      expect.objectContaining({ price: 96200, title: 'Intraday TP1' }),
      expect.objectContaining({ price: 96300, title: 'Intraday TP2' }),
      expect.objectContaining({ price: 96400, title: 'Intraday TP3' }),
    ])
  })

  it('draws every live trade of the instrument, numbered when there are several', () => {
    const scalp = trade({ id: 12, tradeType: 'SCALP', createdAt: '2026-12-11T10:00:00Z' })
    const swing = trade({ id: 13, tradeType: 'SWING', createdAt: '2026-12-11T11:00:00Z' })
    const gold = trade({ id: 14, symbol: 'XAUTUSD' })

    const live = liveTradesOn([scalp, swing, gold], 'BTCUSD')
    expect(live.map((t) => t.id)).toEqual([13, 12])

    const titles = liveTradesLevels(live).map((l) => l.title)
    expect(titles).toContain('Swing #13 SL')
    expect(titles).toContain('Scalp #12 TP1')
    expect(liveTradesLevels([scalp]).map((l) => l.title)).toContain('Scalp SL')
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

  it('marks where a missing stop was put back', () => {
    expect(noteText({ type: 'STOP_RESTORED', detail: '', at: '' })).toBe('Stop put back on Delta')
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
