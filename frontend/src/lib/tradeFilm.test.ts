import { describe, expect, it } from 'vitest'
import type { Trade } from '../api/autopilotTypes'
import type { FilmCandles, FilmStep } from '../api/tradeFilmTypes'
import {
  filmBars,
  filmedTrade,
  filmFrame,
  filmRange,
  nextStop,
  restOf,
  stepWords,
  type FilmedTrade,
} from './tradeFilm'

const iso = (seconds: number) => new Date(seconds * 1000).toISOString()
/** Ten one minute candles from 600, each closing one point higher; the film starts at 780. */
const FILM: FilmCandles = {
  from: iso(780),
  candleSeconds: 60,
  note: null,
  candles: Array.from({ length: 10 }, (_, i) => ({
    time: 600 + 60 * i,
    open: 100 + i,
    high: 101 + i,
    low: 100 + i,
    close: 101 + i,
  })),
}
/** A buy at 104, open from 850 to 1100. */
const BUY: FilmedTrade = {
  buy: true,
  entry: 104,
  stop: 100,
  targets: [
    { title: 'TP1', price: 106 },
    { title: 'TP3', price: 120 },
  ],
  exit: 108,
  openedAt: 850,
  closedAt: 1100,
  result: '+$4.00',
}
const STEPS: FilmStep[] = [
  { at: iso(500), kind: 'PLAN', code: null, text: 'Support.' },
  { at: iso(850), kind: 'TRADE', code: 'FILLED', text: '1 contracts at 104' },
  {
    at: iso(970),
    kind: 'TRADE',
    code: 'STOP_MOVED',
    text: 'Stop moved to break-even: 100 to 104.5.',
  },
  { at: iso(5000), kind: 'REVIEW', code: 'NORMAL_LOSS', text: 'Wait.' },
]
const frame = (position: number, trade = BUY) =>
  filmFrame(FILM, filmBars(FILM), STEPS, trade, position)

describe('trade film (ADR-0206)', () => {
  it('starts with the candle that runs when the film begins', () => {
    expect(filmRange(FILM)).toEqual({ first: 3, last: 9 })
  })

  it('shows before the entry only what was known then', () => {
    const f = frame(3)
    expect(f.phase).toBe('BEFORE')
    expect(f.steps).toHaveLength(1)
    expect(f.levels).toEqual([])
    expect(f.points).toBeNull()
  })

  it('follows the trade, its moved stop and the next target', () => {
    const open = frame(4)
    expect(open).toMatchObject({ phase: 'OPEN', points: 1, toStop: 5, toTarget: 1 })
    expect(open.zone).toMatchObject({ from: 840, stop: 100, target1: 106, lastTarget: 120 })
    const moved = frame(6)
    expect(moved.levels.find((l) => l.title === 'Stop')?.price).toBe(104.5)
    expect(moved.toTarget).toBe(13)
  })

  it('ends with the exit price and, on the last candle, what was learned', () => {
    expect(frame(8)).toMatchObject({ phase: 'ENDED', points: 4, toStop: null, zone: null })
    expect(frame(8).steps).toHaveLength(3)
    expect(frame(9).steps).toHaveLength(4)
  })

  it('counts points of a sell the other way', () => {
    expect(frame(4, { ...BUY, buy: false, stop: 110, targets: [] })).toMatchObject({
      points: -1,
      toStop: 5,
      toTarget: null,
    })
  })

  it('jumps to the candle where the next step is known, and rests there', () => {
    expect(nextStop(FILM, STEPS, 3)).toBe(4)
    expect(nextStop(FILM, STEPS, 4)).toBe(6)
    expect(nextStop(FILM, STEPS, 6)).toBe(9)
    expect(nextStop(FILM, STEPS.slice(0, 3), 6)).toBeNull()
    expect(nextStop(FILM, STEPS, 9)).toBeNull()
    expect(restOf(1, 2, 5)).toBe(2500)
    expect(restOf(2, 2, 5)).toBe(200)
  })

  it('says when a read went against the open trade, never before it', () => {
    const read = (at: number): FilmStep => ({ at: iso(at), kind: 'READ', code: 'SHORT', text: '' })
    expect(stepWords(read(900), true, 850).title).toContain('against this trade')
    expect(stepWords(read(800), true, 850).title).not.toContain('against')
    expect(stepWords(read(900), false, 850).title).not.toContain('against')
  })

  it('names one target "Target" and three TP1 to TP3', () => {
    const trade = {
      direction: 'SHORT',
      openedAt: iso(850),
      closedAt: iso(1100),
      entryPrice: '104',
      stopPrice: '108',
      takeProfitPrice: '90',
      exitPrice: '95',
      target1: '100',
      target2: '95',
      target3: '90',
    } as Trade
    const titles = (t: Trade) => filmedTrade(t, '')?.targets.map((x) => x.title)
    expect(titles(trade)).toEqual(['TP1', 'TP2', 'TP3'])
    expect(titles({ ...trade, target1: '90', target2: '90' })).toEqual(['Target'])
    expect(filmedTrade({ ...trade, entryPrice: null }, '')).toBeNull()
  })
})
