import { describe, expect, it } from 'vitest'
import type { LevelCall, ReadyTrade } from '../api/insightsTypes'
import { chartPlan, levelPath, nextTrade, pathSentence, tradeSentence } from './aiPlan'

const call = (over: Partial<LevelCall> = {}): LevelCall => ({
  decisionId: 1,
  madeAt: '2026-12-22T05:00:00Z',
  level: '3640',
  side: 'RESISTANCE',
  expect: 'TURN_BACK',
  target: '3620',
  points: '20',
  reason: 'Buyers are tired.',
  result: 'WAITING',
  settledAt: null,
  ...over,
})

const trade = (over: Partial<ReadyTrade> = {}): ReadyTrade => ({
  id: 1,
  symbol: 'XAUTUSD',
  direction: 'SHORT',
  setupType: 'FAKE_BREAK',
  conviction: 4,
  triggerPrice: '3640',
  stopPrice: '3646',
  target1: '3630',
  target2: '0',
  target3: '0',
  reason: 'Sell the turn.',
  createdAt: '2026-12-22T05:00:00Z',
  expiresAt: '2026-12-22T07:00:00Z',
  sourceDecisionId: 1,
  ...over,
})

const prices = (c: LevelCall, now: number) => levelPath(c, now)?.points.map((p) => p.price)

describe('levelPath', () => {
  it('goes to the level first, then to the target', () => {
    expect(prices(call(), 3630)).toEqual([3630, 3640, 3620])
    expect(levelPath(call(), 3630)).toMatchObject({ turn: 1, up: false, label: 'Turns back' })
    const broken = call({ side: 'SUPPORT', level: '3620', expect: 'BREAK', target: '3605' })
    expect(prices(broken, 3630)).toEqual([3630, 3620, 3605])
  })

  it('pokes past the level on a fake breakout, on either side', () => {
    expect(prices(call({ expect: 'FAKE_BREAK' }), 3630)).toEqual([3630, 3640, 3645, 3620])
    const below = call({ side: 'SUPPORT', level: '3620', expect: 'FAKE_BREAK', target: '3640' })
    expect(prices(below, 3630)).toEqual([3630, 3620, 3615, 3640])
    expect(levelPath(below, 3630)).toMatchObject({ turn: 2, up: true })
  })

  it('goes straight to the target once price is at the level', () => {
    expect(prices(call({ result: 'AT_LEVEL' }), 3636)).toEqual([3636, 3620])
    // the live price is past the level before the server's next check
    expect(prices(call({ expect: 'BREAK', target: '3660' }), 3642)).toEqual([3642, 3660])
  })

  it('draws nothing when the target is already behind the price or a number is broken', () => {
    expect(levelPath(call({ result: 'AT_LEVEL' }), 3619)).toBeNull()
    expect(levelPath(call({ expect: 'BREAK', target: '3660' }), 3661)).toBeNull()
    expect(levelPath(call({ target: 'x' }), 3630)).toBeNull()
  })
})

describe('nextTrade and chartPlan', () => {
  it('picks the waiting trade nearest to the price', () => {
    const near = trade({ id: 2, triggerPrice: '3634' })
    expect(nextTrade([trade(), near, trade({ id: 3, triggerPrice: '3600' })], 3630)).toBe(near)
    expect(nextTrade([trade({ stopPrice: '0' })], 3630)).toBeUndefined()
    expect(nextTrade([], 3630)).toBeUndefined()
  })

  it('combines both, and is null when there is nothing to draw', () => {
    expect(chartPlan([call()], trade(), 3630)).toMatchObject({
      paths: [{ label: 'Turns back' }],
      trade: { buy: false, trigger: 3640, stop: 3646, target: 3630 },
    })
    expect(chartPlan([], undefined, 3630)).toBeNull()
    expect(chartPlan([call()], trade(), undefined)).toBeNull()
  })
})

describe('sentences', () => {
  it('says what is expected and what the AI waits for', () => {
    expect(pathSentence(call({ expect: 'FAKE_BREAK' }), 3630)).toBe(
      'If price rises to 3640: fake breakout, then down 20 points to 3620.',
    )
    expect(pathSentence(call({ result: 'AT_LEVEL' }), 3636)).toBe(
      'Price has reached 3640: turns back, then down 20 points to 3620.',
    )
    expect(tradeSentence(trade())).toBe('Waiting to sell at 3640. Target 3630, stop 3646.')
    expect(
      tradeSentence(
        trade({
          strategy: {
            code: 'BREAK_RETEST',
            name: 'Break and retest',
            meaning: '',
            origin: 'AI_PLAN',
            originText: '',
            reason: null,
          },
        }),
      ),
    ).toBe('Waiting to sell at 3640. Target 3630, stop 3646. Strategy: Break and retest.')
  })
})
