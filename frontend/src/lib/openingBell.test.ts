import { describe, expect, it } from 'vitest'
import type { OpeningBellOpen } from '../api/autopilotTypes'
import { openStatusLine, setupLine, waitingLabel } from './openingBell'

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
    const sameDay = new Date(open.opensAt)
    expect(openStatusLine({ ...open, phase: 'WAITING' }, price, sameDay)).toMatch(
      /^Opens at \d\d:\d\d\./,
    )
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
    ).toMatch(
      /Breakout up spotted: a buy near 2663 \(stop 2655, target 2670\) was suggested to the AI$/,
    )
  })
})

describe('waiting for an open on another day', () => {
  it('names the day instead of saying later today', () => {
    const friday = new Date('2026-12-18T20:00:00Z')
    const monday = { ...open, phase: 'WAITING' as const, opensAt: '2026-12-21T08:00:00Z' }
    expect(waitingLabel(monday, friday)).toBe('Next open')
    expect(openStatusLine(monday, price, friday)).toMatch(/^Opens at \w{3} \d\d:\d\d\./)
    expect(waitingLabel({ ...monday, opensAt: friday.toISOString() }, friday)).toBe('Later today')
  })
})
