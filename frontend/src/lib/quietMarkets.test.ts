import { describe, expect, it } from 'vitest'
import { holidayLine } from './quietMarkets'

const holiday = {
  name: 'Christmas Day',
  action: 'PAUSE' as const,
  startsAt: '2026-12-24T22:00:00Z',
  endsAt: '2026-12-25T22:00:00Z',
}

describe('holidayLine', () => {
  it('says what happens today and until when', () => {
    expect(holidayLine(holiday)).toMatch(/^Christmas Day: .*no new trades until \w{3} \d+ Dec/)
    expect(holidayLine({ ...holiday, action: 'HALF_SIZE' })).toContain('half size until')
  })

  it('says nothing on a normal day or for an older server', () => {
    expect(holidayLine(null)).toBeNull()
    expect(holidayLine(undefined)).toBeNull()
  })
})
