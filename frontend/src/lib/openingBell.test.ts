import { describe, expect, it } from 'vitest'
import type { OpeningBellOpen } from '../api/autopilotTypes'
import { openStatusLine, setupLine } from './openingBell'

const price = (v: number) => String(v)

const open: OpeningBellOpen = {
  symbol: 'XAUTUSD',
  session: 'London open',
  opensAt: '2026-12-16T08:00:00Z',
  rangeEndsAt: '2026-12-16T08:15:00Z',
  windowEndsAt: '2026-12-16T08:45:00Z',
  phase: 'WATCHING',
  rangeHigh: 2660,
  rangeLow: 2650,
  setups: [],
}

describe('openStatusLine', () => {
  it('says what each phase means', () => {
    expect(openStatusLine({ ...open, phase: 'WAITING' }, price)).toMatch(/^Opens at \d\d:\d\d/)
    expect(openStatusLine({ ...open, phase: 'MARKING_RANGE' }, price)).toMatch(/Marking the range/)
    expect(openStatusLine(open, price)).toMatch(
      /^Range 2650 to 2660 \(10 points\)\. Watching for a breakout or fake-out until/,
    )
    expect(openStatusLine({ ...open, phase: 'DONE' }, price)).toMatch(/No clean breakout/)
  })

  it('handles a missing range', () => {
    expect(openStatusLine({ ...open, rangeHigh: null, rangeLow: null }, price)).toMatch(
      /^Range not available/,
    )
  })
})

describe('setupLine', () => {
  it('names the side and the plan', () => {
    expect(
      setupLine(
        {
          kind: 'BREAKOUT',
          direction: 'LONG',
          headline: 'Breakout up',
          at: '2026-12-16T08:20:00Z',
          entry: 2663,
          stop: 2655,
          target1: 2670,
          target2: 2680,
        },
        price,
      ),
    ).toMatch(/Breakout up: the AI was asked about a buy near 2663 \(stop 2655, target 2670\)$/)
  })
})
