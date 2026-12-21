import { describe, expect, it } from 'vitest'
import { myLevelLines, snapToTick } from './myLevels'

describe('your chart levels (ADR-0111)', () => {
  it('snaps a clicked price to the tick', () => {
    expect(snapToTick(2650.26, '0.5')).toBe('2650.5')
    expect(snapToTick(97123.4, '1')).toBe('97123')
    expect(snapToTick(1.234, undefined)).toBe('1.23')
  })

  it('draws each level as an amber line titled with its label', () => {
    const lines = myLevelLines([
      {
        id: 1,
        symbol: 'XAUTUSD',
        price: '2650.5',
        note: 'old high',
        createdAt: '2026-12-21T09:00:00Z',
        lastReachedAt: null,
      },
    ])
    expect(lines).toEqual([
      expect.objectContaining({ price: 2650.5, kind: 'mine', title: 'Your level · old high' }),
    ])
  })
})
