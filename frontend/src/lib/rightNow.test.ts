import { describe, expect, it } from 'vitest'
import type { AutopilotStatus, CalendarEvent } from '../api/autopilotTypes'
import type { MarketClosure } from '../api/insightsTypes'
import { headline, marketHours, nextNews, soonText, stateBadge, statusAlerts } from './rightNow'

/** Sunday noon, local time, so the texts do not depend on the machine's time zone. */
const NOW = new Date(2026, 11, 27, 12, 0).getTime()
/** Monday 04:30, local time. */
const MONDAY = new Date(2026, 11, 28, 4, 30).toISOString()
const MARKETS = ['BTCUSD', 'XAUTUSD']

/** A closure of one market. */
const closure = (symbol: string, over: Partial<MarketClosure> = {}): MarketClosure => ({
  symbol,
  reason: 'Weekend pause',
  holiday: null,
  reopensAt: MONDAY,
  ...over,
})

/** An autopilot that may trade and has used nothing of today's limits. */
const status = (over: Partial<AutopilotStatus> = {}): AutopilotStatus => ({
  mode: 'EXCHANGE',
  state: 'ACTIVE',
  reasons: [],
  until: null,
  meters: {
    equityAtReset: 200,
    pnlToday: 0,
    lossLimit: 6,
    tradesToday: 0,
    maxTrades: 4,
    openPositions: 0,
    maxOpenPositions: 2,
    lossStreak: 0,
    lossStreakLimit: 2,
    cooldownUntil: null,
    nextEvent: null,
  },
  latency: { state: 'HEALTHY', reason: null, p95Ms: 180, lastTickAgeMs: {}, resumesAt: null },
  killedAt: null,
  resumeAt: null,
  nextReset: MONDAY,
  recentEvents: [],
  ...over,
})

const OPEN = marketHours([], MARKETS)
const CLOSED = marketHours(
  MARKETS.map((s) => closure(s)),
  MARKETS,
)
const NONE = { open: 0, waiting: 0 }

describe('marketHours', () => {
  it('is closed only when every followed market is closed', () => {
    expect(OPEN).toMatchObject({ allClosed: false, open: MARKETS, reopensAt: null })
    expect(CLOSED).toMatchObject({ allClosed: true, open: [], reopensAt: MONDAY })
    expect(marketHours([closure('XAUTUSD')], MARKETS)).toMatchObject({
      allClosed: false,
      open: ['BTCUSD'],
    })
  })

  it('takes the first reopening, and none when it is not known', () => {
    const later = new Date(2026, 11, 29).toISOString()
    const hours = marketHours(
      [closure('BTCUSD', { reopensAt: later }), closure('XAUTUSD')],
      MARKETS,
    )
    expect(hours.reopensAt).toBe(MONDAY)
    expect(marketHours([closure('BTCUSD', { reopensAt: null })], ['BTCUSD']).reopensAt).toBeNull()
  })
})

describe('soonText', () => {
  it('is as short as it can be while still clear', () => {
    expect(soonText(new Date(2026, 11, 27, 19, 20).toISOString(), NOW)).toBe('19:20')
    expect(soonText(MONDAY, NOW)).toBe('Mon 04:30')
    expect(soonText(new Date(2027, 0, 4, 4, 30).toISOString(), NOW)).toBe('Mon 4 Jan 04:30')
  })
})

describe('stateBadge', () => {
  it('does not say ready to trade while every market is closed', () => {
    expect(stateBadge(status(), OPEN, NOW)).toEqual({ label: 'Ready to trade', tone: 'ok' })
    expect(stateBadge(status(), CLOSED, NOW)).toEqual({
      label: 'Closed until Mon 04:30',
      tone: 'closed',
    })
    expect(stateBadge(status({ state: 'KILLED' }), CLOSED, NOW).label).toBe('Stopped by you')
  })
})

describe('headline', () => {
  it('says it is watching, or how many trades run', () => {
    expect(headline(status(), OPEN, NONE, NOW)).toMatchObject({
      title: 'Watching Bitcoin and Gold for a trade',
      text: 'Orders go to Delta.',
      tone: 'ok',
    })
    expect(headline(status(), OPEN, { open: 1, waiting: 1 }, NOW).title).toBe('1 trade running')
    expect(headline(status(), OPEN, { open: 0, waiting: 1 }, NOW).title).toBe(
      '1 order waiting for the entry price',
    )
  })

  it('never says it is watching when the trades could not be read', () => {
    expect(headline(status(), OPEN, null, NOW).title).toBe('Ready to trade')
  })

  it('says when there is no room, when it is practice, and which market is closed', () => {
    const full = status({ mode: 'PAPER' })
    full.meters.openPositions = 2
    const gold = marketHours([closure('XAUTUSD')], MARKETS)
    expect(headline(full, gold, { open: 2, waiting: 0 }, NOW).text).toBe(
      'Practice only: no orders go to Delta. No room for another trade until one closes (limit 2). Gold is closed until Mon 04:30.',
    )
  })

  it('names the weekend or the holiday, and says open trades are looked after', () => {
    expect(headline(status(), CLOSED, NONE, NOW)).toEqual({
      title: 'Closed for the weekend',
      text: 'The autopilot starts again Mon 04:30.',
      tone: 'closed',
    })
    const christmas = marketHours([closure('BTCUSD', { holiday: 'Christmas Day' })], ['BTCUSD'])
    const h = headline(status(), christmas, { open: 1, waiting: 0 }, NOW)
    expect(h.title).toBe('Closed for Christmas Day')
    expect(h.text).toContain('Open trades are still looked after.')
  })

  it('puts a stop by hand above closed markets, and says when nothing is known', () => {
    expect(headline(status({ state: 'KILLED' }), CLOSED, NONE, NOW)).toMatchObject({
      title: 'Stopped by you',
      tone: 'stop',
    })
    expect(headline(null, OPEN, NONE, NOW).title).toBe('Autopilot status not confirmed')
  })
})

describe('nextNews', () => {
  /** An event some hours from now. */
  const event = (title: string, hours: number, impact: CalendarEvent['impact']): CalendarEvent => ({
    id: hours,
    title,
    eventTime: new Date(NOW + hours * 3_600_000).toISOString(),
    impact,
    source: 'FEED',
  })

  it('takes the nearest big event of the coming hours', () => {
    const events = [
      event('Fed decision', 9, 'HIGH'),
      event('US jobs', 3, 'HIGH'),
      event('Small news', 1, 'LOW'),
      event('Past', -1, 'HIGH'),
    ]
    expect(nextNews(events, NOW)).toBe('US jobs at 15:00')
    expect(nextNews([event('Too far', 30, 'HIGH')], NOW)).toBeNull()
  })
})

describe('statusAlerts', () => {
  it('is empty on a normal day, and does not repeat the headline', () => {
    expect(statusAlerts(status(), OPEN)).toEqual([])
    expect(statusAlerts(status({ state: 'PAUSED', reasons: ['Prices are late.'] }), OPEN)).toEqual(
      [],
    )
  })

  it('lists a pause hidden behind closed markets', () => {
    const [alert] = statusAlerts(status({ state: 'PAUSED', reasons: ['Prices are late.'] }), CLOSED)
    expect(alert).toEqual({ title: 'Paused', text: 'Prices are late.', to: '/autopilot' })
  })

  it('says why trades are smaller', () => {
    const titles = statusAlerts(
      status({
        holiday: { name: 'Boxing Day', action: 'HALF_SIZE', startsAt: MONDAY, endsAt: MONDAY },
        recovery: {
          on: true,
          brakePct: 5,
          recovering: true,
          peak: 200,
          balance: 188,
          fallPct: 6,
          recoverAt: 194,
          riskPct: 1.5,
        },
      }),
      OPEN,
    ).map((a) => a.title)
    expect(titles).toEqual(['Holiday: half size', 'Recovery mode: half size'])
  })
})
