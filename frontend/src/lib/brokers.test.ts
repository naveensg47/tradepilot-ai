import { describe, expect, it } from 'vitest'
import { BROKERS, brokerOf, DELTA, isAlertOf, ZERODHA } from './brokers'

describe('brokerOf', () => {
  it.each(['/', '/positions', '/settings/alerts', '/zerodha-old'])('keeps %s on Delta', (path) => {
    expect(brokerOf(path)).toBe(DELTA)
  })

  it.each(['/zerodha', '/zerodha/settings/alerts'])('puts %s on Zerodha', (path) => {
    expect(brokerOf(path)).toBe(ZERODHA)
  })

  it.each(BROKERS.map((b) => [b.name, b] as const))(
    'keeps every menu entry of %s inside that account',
    (_, broker) => {
      const pages = broker.areas.flatMap((a) => [a.to, ...(a.tabs ?? []).map((t) => t.to)])
      expect(pages.map(brokerOf).every((b) => b === broker)).toBe(true)
      expect(brokerOf(broker.settings)).toBe(broker)
    },
  )
})

describe('isAlertOf', () => {
  it('gives every alert to exactly one account, a new one to Delta', () => {
    expect(isAlertOf(ZERODHA, 'indexSuggestion')).toBe(true)
    expect(isAlertOf(DELTA, 'indexSuggestion')).toBe(false)
    expect(isAlertOf(DELTA, 'somethingNew')).toBe(true)
    expect(isAlertOf(ZERODHA, 'somethingNew')).toBe(false)
  })
})
