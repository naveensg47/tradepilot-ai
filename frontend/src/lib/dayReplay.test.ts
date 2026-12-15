import { describe, expect, it } from 'vitest'
import {
  candleSeconds,
  frameAt,
  nextMoment,
  seconds,
  startClock,
  toReplayBars,
  yesterday,
} from './dayReplay'
import { at, FROM, sampleDay } from './dayReplay.fixture'

describe('day replay playback', () => {
  const day = sampleDay()
  const bars = toReplayBars(day)

  it('starts an hour before the first moment and finds the next one', () => {
    expect(startClock(day)).toBe(FROM + 10 * 60)
    expect(nextMoment(day, seconds(at(70)))).toBe(seconds(at(90)))
    expect(nextMoment(day, seconds(at(140)))).toBeNull()
    expect(candleSeconds(day)).toBe(60)
  })

  it('shows only candles that had opened, as a prefix of the same objects', () => {
    const frame = frameAt(day, bars, FROM + 30 * 60)
    expect(frame.bars).toHaveLength(30)
    expect(frame.bars[0]).toBe(bars[0])
    // The chart shows IST: the first candle (00:01 IST) is drawn at 00:01 "UTC".
    expect(bars[0].time).toBe(Date.parse('2026-12-14T00:01:00Z') / 1000)
    expect(frame.current).toBe(-1)
  })

  it('draws an armed plan as trigger, stop and first target', () => {
    const frame = frameAt(day, bars, seconds(at(80)))
    expect(frame.levels.map((l) => l.title)).toEqual(['Buy at', '#7 stop', '#7 TP1'])
    expect(frame.levels[0].kind).toBe('readyLong')
    expect(frame.markers).toHaveLength(1)
    expect(frame.current).toBe(0)
  })

  it('swaps the plan for the open trade with targets 1-3 and its zone', () => {
    const frame = frameAt(day, bars, seconds(at(125)))
    expect(frame.levels.map((l) => l.title)).toEqual(['Entry', 'Stop', 'TP1', 'TP2', 'TP3'])
    expect(frame.zone).toMatchObject({ entry: 2650.4, stop: 2642, target1: 2658, lastTarget: 2675 })
    expect(frame.markers.map((m) => m.kind)).toEqual(['step', 'step', 'long', 'note'])
    expect(frame.markers[3].text).toBe('TP1')
  })

  it('clears the lines once the trade is closed and labels the exit with its result', () => {
    const frame = frameAt(day, bars, seconds(at(150)))
    expect(frame.levels).toEqual([])
    expect(frame.zone).toBeNull()
    expect(frame.markers.at(-1)).toMatchObject({ kind: 'note', text: 'Exit +$24.00' })
    expect(frame.current).toBe(4)
  })

  it("defaults to yesterday in the trader's zone", () => {
    // 15 Dec 01:00 IST is still 14 Dec in UTC; yesterday in IST is 14 Dec.
    expect(yesterday(Date.parse('2026-12-14T19:30:00Z'))).toBe('2026-12-14')
  })
})
