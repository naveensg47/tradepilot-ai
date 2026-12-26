import { describe, expect, it } from 'vitest'
import type { SizeByResultsRow } from '../api/sizeByResultsTypes'
import { smallerGroups } from './sizeByResults'

/** A row that trades at its usual size unless told otherwise. */
function row(part: Partial<SizeByResultsRow>): SizeByResultsRow {
  return {
    symbol: 'BTCUSD',
    style: 'SCALP',
    share: 1,
    basis: 'MARKET',
    trades: 10,
    winners: 3,
    averageR: '-0.42',
    ...part,
  }
}

describe('smallerGroups (ADR-0138)', () => {
  it('says one line when the whole market trades smaller', () => {
    const rows = (['SCALP', 'INTRADAY', 'SWING'] as const).map((style) =>
      row({ style, share: 0.5 }),
    )
    expect(smallerGroups({ enabled: true, rows })).toEqual([
      {
        key: 'BTCUSD',
        title: 'Bitcoin trades at half size',
        text: '3 of the last 10 made money, and together they lost after fees. Full size returns when results recover.',
      },
    ])
  })

  it('names the types when only some trade smaller', () => {
    const rows = [
      row({ style: 'SCALP', share: 0.5 }),
      row({ style: 'INTRADAY', basis: 'TYPE' }),
      row({ style: 'SWING', share: 0.5 }),
      row({ symbol: 'XAUTUSD', style: 'INTRADAY', basis: 'TYPE', share: '0.5' }),
      row({ symbol: 'XAUTUSD', style: 'SWING' }),
    ]
    expect(smallerGroups({ enabled: true, rows }).map((g) => g.title)).toEqual([
      'Bitcoin scalps and swings at half size',
      'Gold intraday trades at half size',
    ])
  })

  it('does not call a small gain a loss while the size is still coming back', () => {
    const [group] = smallerGroups({ enabled: true, rows: [row({ share: 0.5, averageR: '0.04' })] })
    expect(group.text).toContain('have not recovered enough yet')
  })

  it('says nothing when every size is usual, the rule is off or nothing is known', () => {
    expect(smallerGroups({ enabled: true, rows: [row({})] })).toEqual([])
    expect(smallerGroups({ enabled: false, rows: [row({ share: 0.5 })] })).toEqual([])
    expect(smallerGroups(undefined)).toEqual([])
  })
})
