import { describe, expect, it } from 'vitest'
import { areaOf, AREAS } from './areas'

describe('areaOf', () => {
  it.each([
    ['/', 'Home'],
    ['/positions', 'Trades'],
    ['/review/journal', 'Trades'],
    ['/markets/BTCUSD', 'Charts'],
    ['/replay', 'Charts'],
    ['/insights/42', 'Autopilot'],
    ['/autopilot/news', 'Autopilot'],
    ['/review/missed', 'Autopilot'],
    ['/review/lab', 'Strategies'],
    ['/review/decisions', 'Strategies'],
    ['/indexes', 'Nifty & Sensex'],
    ['/my-trades', 'Results'],
    ['/settings/discipline', 'Settings'],
  ])('puts %s under %s', (path, label) => {
    expect(areaOf(path)?.label).toBe(label)
  })

  it('does not match an address that only starts with the same letters', () => {
    expect(areaOf('/reports-old')).toBeUndefined()
  })
})

describe('AREAS', () => {
  it('lists every page once, so only one entry is ever lit', () => {
    const pages = AREAS.flatMap((a) => a.tabs?.map((t) => t.to) ?? [a.to])
    expect(new Set(pages).size).toBe(pages.length)
  })
})
