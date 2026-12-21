import { describe, expect, it } from 'vitest'
import type { DeliveryHealth } from '../api/alertsTypes'
import { deliveryLines, deliveryState } from './deliveryHealth'

const base: DeliveryHealth = {
  ready: true,
  since: '2026-12-21T08:00:00Z',
  sent: 0,
  failed: 0,
  chartFallbacks: 0,
  lastSentAt: null,
  lastFailedAt: null,
  lastFailure: null,
  lastChartFallbackAt: null,
}
const when = (iso: string) => iso.slice(11, 16)

describe('delivery health (U15)', () => {
  it('says nothing yet, ok, or a problem when the failure is newer than the last send', () => {
    expect(deliveryState(base)).toBe('NOTHING_YET')
    expect(deliveryState({ ...base, ready: false })).toBe('OFF')
    const ok = { ...base, sent: 3, lastSentAt: '2026-12-21T10:00:00Z' }
    expect(deliveryState(ok)).toBe('OK')
    expect(
      deliveryState({ ...ok, lastFailedAt: '2026-12-21T10:05:00Z', lastFailure: 'UNREACHABLE' }),
    ).toBe('PROBLEM')
  })

  it('makes a failed chart and the failure kind explicit', () => {
    const lines = deliveryLines(
      {
        ...base,
        sent: 2,
        lastSentAt: '2026-12-21T10:00:00Z',
        lastFailedAt: '2026-12-21T10:05:00Z',
        lastFailure: 'REFUSED',
        chartFallbacks: 1,
        lastChartFallbackAt: '2026-12-21T09:00:00Z',
      },
      when,
    )
    expect(lines).toEqual([
      'Last alert reached Telegram 10:00. 2 sent since the app started.',
      'Telegram refused a message 10:05. Check the bot token and chat id.',
      '1 chart was refused by Telegram and sent as text only (last 09:00).',
    ])
  })
})
