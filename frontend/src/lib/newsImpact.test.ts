import { describe, expect, it } from 'vitest'
import type { CalendarEvent, MarketImpact, PastRelease } from '../api/autopilotTypes'
import { groupNews, moveText, releaseRows, timesNormal } from './newsImpact'

const NOW = Date.parse('2027-01-13T12:00:00Z')

const event = (over: Partial<CalendarEvent>): CalendarEvent => ({
  id: 1,
  title: 'US CPI m/m',
  eventTime: '2027-01-13T13:30:00Z',
  impact: 'HIGH',
  source: 'FEED',
  kind: 'CPI',
  ...over,
})

describe('groupNews', () => {
  it('shows titles that are one piece of news as one row', () => {
    const groups = groupNews(
      [
        event({
          id: 3,
          title: 'US FOMC Press Conference',
          kind: 'FOMC',
          eventTime: '2027-01-13T19:30:00Z',
        }),
        event({
          id: 2,
          title: 'US Federal Funds Rate',
          kind: 'FOMC',
          eventTime: '2027-01-13T19:00:00Z',
        }),
        event({}),
        event({ id: 4, title: 'US Core CPI m/m' }),
      ],
      NOW,
    )
    expect(groups.map((g) => g.titles)).toEqual([
      ['CPI m/m', 'Core CPI m/m'],
      ['Federal Funds Rate', 'FOMC Press Conference'],
    ])
    expect(groups[1].time).toBe('2027-01-13T19:00:00Z')
  })

  it('keeps news without a known past apart and leaves out what is already out', () => {
    const groups = groupNews(
      [
        event({ title: 'US Fed Chair Speaks', kind: null }),
        event({ title: 'US President Speaks', kind: null, impact: 'MEDIUM' }),
        event({ eventTime: '2027-01-13T11:00:00Z' }),
      ],
      NOW,
    )
    expect(groups.map((g) => [g.titles[0], g.pauses])).toEqual([
      ['Fed Chair Speaks', true],
      ['President Speaks', false],
    ])
  })
})

describe('moveText', () => {
  it('turns a percent into points at the price now', () => {
    expect(moveText(1.06, 49_000)).toBe('519 points')
    expect(moveText(-0.53, 3_600)).toBe('19.1 points')
    expect(moveText(0.53, null)).toBe('0.53%')
  })
})

describe('timesNormal', () => {
  it('compares with an ordinary hour', () => {
    const market = { hour: 1.06, normalHour: 0.44 } as MarketImpact
    expect(timesNormal(market)).toBe('2.4 times a normal hour')
    expect(timesNormal({ ...market, hour: 0.45 })).toBe('About a normal hour')
  })
})

describe('releaseRows', () => {
  it('puts both markets of a release on one row, newest first', () => {
    const move = (time: string, symbol: string): PastRelease => ({
      time,
      symbol,
      max15: 0.1,
      max60: 0.2,
      end60: 0.1,
      end240: 0.1,
    })
    const rows = releaseRows([
      move('2026-11-10T13:30:00Z', 'BTCUSD'),
      move('2026-12-10T13:30:00Z', 'XAUTUSD'),
      move('2026-12-10T13:30:00Z', 'BTCUSD'),
    ])
    expect(rows.map((r) => Object.keys(r.moves).length)).toEqual([2, 1])
  })
})
