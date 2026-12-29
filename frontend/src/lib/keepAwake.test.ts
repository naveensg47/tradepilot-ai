import { describe, expect, it } from 'vitest'
import { awakeChip, lastSleepLine } from './keepAwake'

const slept = {
  state: 'ON' as const,
  lastSleep: { from: '2026-12-23T04:00:00Z', to: '2026-12-23T10:54:00Z', seconds: 24_840 },
}

describe('awakeChip', () => {
  it('says the Mac is kept awake, and warns when it is not', () => {
    expect(awakeChip({ state: 'ON', lastSleep: null })).toMatchObject({ ok: true })
    expect(awakeChip({ state: 'FAILED', lastSleep: null })).toMatchObject({ ok: false })
    expect(awakeChip({ state: 'SWITCHED_OFF', lastSleep: null })?.text).toContain('is off')
  })

  it('says nothing when it does not matter', () => {
    expect(awakeChip({ state: 'NOT_NEEDED', lastSleep: null })).toBeNull()
    expect(awakeChip({ state: 'NOT_SUPPORTED', lastSleep: null })).toBeNull()
    expect(awakeChip(undefined)).toBeNull()
  })
})

describe('lastSleepLine', () => {
  it('shows a sleep for a day, then drops it', () => {
    expect(lastSleepLine(slept, Date.parse('2026-12-23T11:00:00Z'))).toContain('6 h 54 min')
    expect(lastSleepLine(slept, Date.parse('2026-12-24T11:00:00Z'))).toBeNull()
  })

  it('says nothing without a sleep or for an older server', () => {
    expect(lastSleepLine({ state: 'ON', lastSleep: null }, 0)).toBeNull()
    expect(lastSleepLine(undefined, 0)).toBeNull()
  })
})
