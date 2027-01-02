import { describe, expect, it } from 'vitest'
import { areaOf, DELTA_AREAS, ZERODHA_AREAS } from './areas'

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
    ['/my-trades', 'Results'],
    ['/settings/discipline', 'Settings'],
  ])('puts %s under %s', (path, label) => {
    expect(areaOf(path, DELTA_AREAS)?.label).toBe(label)
  })

  it.each([
    ['/zerodha', 'Home'],
    ['/zerodha/charts', 'Charts'],
    ['/zerodha/options', 'Options'],
    ['/zerodha/trades', 'Trades'],
    ['/zerodha/trades/scalp', 'Trades'],
    ['/zerodha/strategies/league', 'Strategies'],
    ['/zerodha/results', 'Results'],
    ['/zerodha/settings/alerts', 'Settings'],
  ])('puts %s under %s on Zerodha, where every address starts with its home', (path, label) => {
    expect(areaOf(path, ZERODHA_AREAS)?.label).toBe(label)
  })

  it('does not match an address that only starts with the same letters', () => {
    expect(areaOf('/reports-old', DELTA_AREAS)).toBeUndefined()
  })
})

describe.each([
  ['Delta', DELTA_AREAS],
  ['Zerodha', ZERODHA_AREAS],
])('the menu of %s', (_, areas) => {
  it('lists every page once, so only one entry is ever lit', () => {
    const pages = areas.flatMap((a) => a.tabs?.map((t) => t.to) ?? [a.to])
    expect(new Set(pages).size).toBe(pages.length)
  })
})
