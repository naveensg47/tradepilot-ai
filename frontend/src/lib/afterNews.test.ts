import { describe, expect, it } from 'vitest'
import type { AfterNewsRelease } from '../api/afterNewsTypes'
import { pauseLine, releaseStatusLine, setupLine } from './afterNews'
import { clockTime } from './openingBell'

const price = (v: number) => String(v)
const NOW = new Date('2026-12-17T13:50:00Z')

const release = (over: Partial<AfterNewsRelease> = {}): AfterNewsRelease => ({
  symbol: 'XAUTUSD',
  event: 'US CPI',
  releasedAt: '2026-12-17T13:30:00Z',
  spikeEndsAt: '2026-12-17T13:35:00Z',
  windowEndsAt: '2026-12-17T14:30:00Z',
  tradesFrom: '2026-12-17T14:00:00Z',
  phase: 'WATCHING',
  spikeHigh: 2662,
  spikeLow: 2649,
  moved: true,
  setups: [],
  ...over,
})

describe('after the news wording', () => {
  it('describes the spike and how long it is watched', () => {
    expect(releaseStatusLine(release(), price, NOW)).toBe(
      `Spike 2649 to 2662 (13 points). Watching for the move to carry on or reverse until ${clockTime('2026-12-17T14:30:00Z')}.`,
    )
  })

  it('says a small spike has nothing to trade', () => {
    expect(releaseStatusLine(release({ moved: false }), price, NOW)).toContain(
      'too small to trade after',
    )
    expect(pauseLine(release({ moved: false }), 30, NOW)).toBe('')
  })

  it('tells when the trader pause lets the first trade in', () => {
    expect(pauseLine(release(), 30, NOW)).toBe(
      `Your pause after big news is 30 minutes, so the first trade can start at ${clockTime('2026-12-17T14:00:00Z')}.`,
    )
    expect(pauseLine(release(), 30, new Date('2026-12-17T14:05:00Z'))).toContain('can start now')
  })

  it('names a setup as a suggestion, not a trade', () => {
    expect(
      setupLine(
        {
          kind: 'FOLLOW_THROUGH',
          direction: 'LONG',
          headline: 'Move carried on up',
          at: '2026-12-17T13:45:00Z',
          entry: 2665,
          stop: 2654.7,
          target1: 2675.3,
          target2: 2685.6,
        },
        price,
      ),
    ).toBe(
      `${clockTime('2026-12-17T13:45:00Z')} Move carried on up spotted: a buy near 2665 (stop 2654.7, target 2675.3) was suggested to the AI`,
    )
  })
})
