import { describe, expect, it } from 'vitest'
import type { SearchResult, StrategyLive, StrategySearch } from '../api/researchTypes'
import {
  foundFor,
  liveLine,
  newestSearchFor,
  practiceLine,
  type Slot,
  slotAdvice,
} from './strategySlots'

const GOLD_SWING: Slot = { symbol: 'XAUTUSD', style: 'SWING' }

function search(id: number, over: Partial<StrategySearch>): StrategySearch {
  return {
    id,
    status: 'DONE',
    request: {},
    progress: null,
    result: null,
    error: null,
    startedAt: '2026-12-25T00:00:00Z',
    finishedAt: null,
    ...over,
  }
}

function found(...verdicts: string[]): SearchResult {
  return {
    candidates: verdicts.map((verdict) => ({ ...GOLD_SWING, verdict })),
    playbooks: null,
  } as unknown as SearchResult
}

function live(over: Partial<StrategyLive>): StrategyLive {
  return {
    adoptedStrategyId: 1,
    ...GOLD_SWING,
    checkedAt: null,
    note: null,
    open: 0,
    closed: 0,
    wins: 0,
    pnl: 0,
    ...over,
  }
}

describe('strategy slots', () => {
  it('uses the newest finished search that covers the slot', () => {
    const searches = [
      search(5, { status: 'RUNNING' }),
      search(4, { request: { symbols: ['BTCUSD'], styles: ['SWING'] } }),
      search(3, { request: { symbols: ['XAUTUSD'], styles: ['SCALP'] } }),
      search(2, { request: { symbols: null, styles: ['SWING', 'SCALP'] } }),
      search(1, {}),
    ]
    expect(newestSearchFor(searches, GOLD_SWING)?.id).toBe(2)
    expect(newestSearchFor(searches.slice(0, 3), GOLD_SWING)).toBeNull()
  })

  it('says when an empty slot is the better choice', () => {
    expect(slotAdvice(null, GOLD_SWING).text).toBe('Not searched yet.')
    expect(slotAdvice(found('FAILED', 'FAILED'), GOLD_SWING).text).toMatch(/Best left empty/)
    expect(slotAdvice(found(), GOLD_SWING).text).toMatch(/Best left empty/)
    expect(slotAdvice(found('PROMISING', 'FAILED'), GOLD_SWING).text).toMatch(/empty is safer/)
    expect(slotAdvice(found('HELD_UP', 'HELD_UP', 'PROMISING'), GOLD_SWING)).toEqual({
      heldUp: 2,
      promising: 1,
      text: '2 passed every check.',
    })
    expect(slotAdvice(found('HELD_UP'), { symbol: 'BTCUSD', style: 'SWING' }).heldUp).toBe(0)
  })

  it('adds up the real trades of a strategy or a playbook', () => {
    expect(liveLine([])).toBe('none yet.')
    expect(liveLine([live({ open: 1 })])).toBe('the first one is running now.')
    expect(liveLine([live({ closed: 1, wins: 0, pnl: -2.5 })])).toBe(
      '0% won (0 of 1 trade), -$2.50 after fees.',
    )
    expect(
      liveLine([
        live({ closed: 3, wins: 2, pnl: 6.4 }),
        live({ closed: 1, wins: 1, pnl: 1, open: 1 }),
      ]),
    ).toBe('75% won (3 of 4 trades), +$7.40 after fees. 1 running now.')
  })

  it('lists only the slot, by name, with those that lost last', () => {
    const stats = { avgR: 0.2, trades: 25 }
    const one = (id: string, over: object) => ({
      id,
      ...GOLD_SWING,
      family: 'BREAKOUT',
      verdict: 'HELD_UP',
      training: stats,
      ...over,
    })
    const result = {
      candidates: [
        one('a', { verdict: 'FAILED', training: { avgR: 2, trades: 25 } }),
        one('b', {}),
        one('c', { style: 'SCALP' }),
        one('d', { symbol: 'BTCUSD' }),
      ],
      playbooks: [one('p', { training: { avgR: 0.4, trades: 25 } })],
    } as unknown as SearchResult
    const names = { a: 'Misty Ox', b: 'Copper Bison', p: 'Royal Whale' }
    const listed = foundFor(search(1, { result, names }), GOLD_SWING)
    expect(listed.map((f) => f.name)).toEqual(['Royal Whale', 'Copper Bison', 'Misty Ox'])
    expect(listed.map((f) => f.kind)).toEqual([
      'Playbook, switches by market',
      'Breakout',
      'Breakout',
    ])
    expect(listed[0].playbook?.id).toBe('p')
    expect(foundFor(null, GOLD_SWING)).toEqual([])
  })
})

describe('practiceLine', () => {
  it('counts the practice trades of a strategy on trial', () => {
    const none = { open: 0, closed: 0, wins: 0, totalR: 0 }
    expect(practiceLine(none)).toBe('no trades yet.')
    expect(practiceLine({ ...none, open: 1 })).toBe('the first trade is running now.')
    expect(practiceLine({ open: 1, closed: 3, wins: 2, totalR: 1.5 })).toBe(
      '2 of 3 trades won, +1.5R after costs. 1 running now.',
    )
  })
})
