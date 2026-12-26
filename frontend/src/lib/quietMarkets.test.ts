import { describe, expect, it } from 'vitest'
import { closureLines, holidayLine } from './quietMarkets'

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
    expect(holidayLine({ ...holiday, name: 'the day after Christmas' })).toMatch(/^The day after/)
  })

  it('says nothing on a normal day or for an older server', () => {
    expect(holidayLine(null)).toBeNull()
    expect(holidayLine(undefined)).toBeNull()
  })
})

describe('closureLines', () => {
  const btc = {
    symbol: 'BTCUSD',
    reason: 'Holiday guard',
    holiday: 'Christmas Day',
    reopensAt: '2026-12-27T23:00:00Z',
  }

  it('says it once for markets that share the reason and the reopening', () => {
    const lines = closureLines([btc, { ...btc, symbol: 'XAUTUSD' }])
    expect(lines).toHaveLength(1)
    expect(lines[0]).toMatch(
      /^Bitcoin and .*[Gg]old.*: closed for Christmas Day\. The AI does not look for trades until \w{3} \d+ Dec/,
    )
  })

  it('names the weekend, and keeps markets with different reopenings apart', () => {
    const lines = closureLines([btc, { ...btc, symbol: 'XAUTUSD', holiday: null, reopensAt: null }])
    expect(lines).toHaveLength(2)
    expect(lines[1]).toContain('closed for the weekend. The AI does not look for trades for now.')
    expect(closureLines([])).toEqual([])
  })
})
