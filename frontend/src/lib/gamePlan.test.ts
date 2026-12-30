import { describe, expect, it } from 'vitest'
import type { GamePlanCard } from '../api/gamePlanTypes'
import { madeLine, momentsLine, notYetLine, planTimeLocal } from './gamePlan'
import { clockTime } from './openingBell'

const card = (over: Partial<GamePlanCard> = {}): GamePlanCard => ({
  enabled: true,
  planTime: '07:00:00',
  planZone: 'Europe/London',
  nextRefreshAt: null,
  plan: null,
  ...over,
})

describe('game plan wording', () => {
  it('shows the plan time in the trader own zone', () => {
    // 07:00 London in December is 07:00 UTC.
    expect(planTimeLocal(card(), new Date('2026-12-17T03:00:00Z'))).toBe(
      clockTime('2026-12-17T07:00:00Z'),
    )
    // In July London is on summer time: 07:00 London is 06:00 UTC.
    expect(planTimeLocal(card(), new Date('2026-07-15T03:00:00Z'))).toBe(
      clockTime('2026-07-15T06:00:00Z'),
    )
  })

  it('explains when the plan comes, or that it is off', () => {
    expect(notYetLine(card(), new Date('2026-12-17T03:00:00Z'))).toContain(
      'an hour before the London open',
    )
    expect(notYetLine(card({ enabled: false }))).toBe('The morning game plan is switched off.')
  })

  it('lists news and opens in local time', () => {
    expect(momentsLine([])).toBe('None scheduled')
    expect(momentsLine([{ name: 'US CPI', at: '2026-12-17T13:30:00Z' }])).toBe(
      `US CPI ${clockTime('2026-12-17T13:30:00Z')}`,
    )
  })

  it('says when a new plan may be asked for', () => {
    const plan = {
      day: '2026-12-17',
      madeAt: '2026-12-17T07:00:00Z',
      written: true,
      unavailable: null,
      watch: null,
      markets: [],
      news: [],
      opens: [],
      skipped: [],
    }
    const sameDay = new Date('2026-12-17T08:00:00Z')
    expect(madeLine(card({ plan }), sameDay)).toBe(`Made at ${clockTime('2026-12-17T07:00:00Z')}`)
    // After midnight the plan is yesterday's, and says so.
    expect(madeLine(card({ plan }), new Date('2026-12-18T08:00:00Z'))).toMatch(/^Made Thu /)
    expect(madeLine(card({ plan, nextRefreshAt: '2026-12-17T07:30:00Z' }))).toContain(
      `new plan possible after ${clockTime('2026-12-17T07:30:00Z')}`,
    )
  })
})
