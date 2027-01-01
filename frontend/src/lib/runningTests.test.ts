import { describe, expect, it } from 'vitest'
import retention from '../../../tools/decision-study/retention.py?raw'
import countertrend from '../../../tools/decision-study/countertrend.py?raw'
import entryRules from '../../../tools/decision-study/entry-evidence.md?raw'
import sizing from '../../../tools/strategy-evidence/forward.py?raw'
import type { AdoptedStrategy, StrategyLive } from '../api/researchTypes'
import { appTrialLines, DATED_TESTS, datedLine, datedLines } from './runningTests'

/** The test with this id. */
const find = (id: string) => DATED_TESTS.find((t) => t.id === id)!
/** Milliseconds of an ISO time. */
const at = (iso: string) => Date.parse(iso)
const exit = find('F6')

describe('datedLine', () => {
  it('says when a test starts', () => {
    expect(datedLine(exit, at('2027-01-01T03:00:00Z'))).toMatchObject({
      progress: 'Starts 4 Jan',
      answer: 'Answer from 10 May',
      due: false,
    })
  })

  it('counts the days from the first to the last moment', () => {
    const progress = (iso: string) => datedLine(exit, at(iso)).progress
    expect(progress('2027-01-04T00:00:00Z')).toBe('Day 1 of 119')
    expect(progress('2027-01-06T12:00:00Z')).toBe('Day 3 of 119')
    expect(progress('2027-05-02T23:59:59Z')).toBe('Day 119 of 119')
    expect(progress('2027-05-03T00:00:00Z')).toBe('All 119 days done')
  })

  it('is due from the answer date, not when the days are over', () => {
    expect(datedLine(exit, at('2027-05-09T23:59:59Z')).due).toBe(false)
    expect(datedLine(exit, at('2027-05-10T00:00:00Z'))).toMatchObject({
      answer: 'Answer can be read now',
      due: true,
    })
  })

  it('names the year of a date in another year', () => {
    expect(datedLine(exit, at('2026-12-31T12:00:00Z')).answer).toBe('Answer from 10 May 2027')
  })
})

it('lists the test that answers first on top', () => {
  expect(datedLines(at('2027-01-10T00:00:00Z')).map((l) => l.id)).toEqual([
    'A6',
    'B2',
    'B5',
    'F6',
    'K',
  ])
})

describe('the dates match the tools that read the answers', () => {
  /** The day of an ISO time in UTC, as the tools write it. */
  const day = (iso: string) => new Date(iso).toISOString().slice(0, 10)

  it('exit test', () => {
    expect(retention).toContain(
      `('${day(exit.from)}', '${day(exit.until)}', '${day(exit.answerFrom)}')`,
    )
  })

  it.each(['B2', 'B5'])('%s', (id) => {
    const { from, until } = find(id)
    expect(countertrend).toContain(`FIRST, LAST = utc('${day(from)}'), utc('${day(until)}')`)
  })

  it('trade size test', () => {
    const { from, until, answerFrom } = find('K')
    expect(sizing).toContain(`START = utc('${day(from)}')`)
    expect(sizing).toContain(`END = utc('${day(until)}')`)
    expect(sizing).toContain(`CUTOFF = utc('${day(answerFrom)}')`)
  })

  it('entry test', () => {
    expect(entryRules).toContain(
      '60 India days from 31 December inclusive until 1 March 2027 exclusive',
    )
    expect(entryRules).toContain('once on 8 March 2027 at 00:00 IST')
    expect(datedLine(find('A6'), at('2027-02-28T18:29:59Z')).progress).toBe('Day 60 of 60')
  })
})

describe('appTrialLines', () => {
  const now = at('2027-01-01T06:00:00Z')
  const results = { won: 1, money: -4.2, resultR: -1.3, parkAtR: 3, open: 0, parkedItself: false }
  const range = { ...results, enabled: true, closed: 3, reviewAfter: 10, markets: [] }
  const news = { ...results, enabled: true, closed: 0, reviewAfter: 20, readings: [] }
  const none = { range: undefined, news: undefined, live: undefined, adopted: undefined }

  it('shows how many trades are in, never how they went', () => {
    const lines = appTrialLines({ ...none, range, news }, now)
    expect(lines.map((l) => [l.name, l.progress, l.answer])).toEqual([
      ['Sideways trial', '3 of 10 trades closed', 'Decide after 10 trades'],
      ['News trades', '0 of 20 trades closed', 'Decide after 20 trades'],
    ])
    expect(JSON.stringify(lines)).not.toMatch(/4\.2|1\.3|won/)
  })

  it('asks for a decision once enough trades are in', () => {
    const [line] = appTrialLines({ ...none, range: { ...range, closed: 12 } }, now)
    expect(line).toMatchObject({
      progress: '12 trades closed',
      answer: 'Time to decide',
      due: true,
    })
  })

  it('leaves out a trial that is switched off or not loaded', () => {
    expect(appTrialLines({ ...none, range: { ...range, enabled: false } }, now)).toEqual([])
    expect(appTrialLines(none, now)).toEqual([])
  })

  it('shows a practising strategy once, by name, and not one that trades already', () => {
    const part = (id: number, regime: string) =>
      ({
        id,
        regime,
        playbookId: 'p',
        name: 'Bold Albatross',
        family: 'BREAKOUT',
      }) as AdoptedStrategy
    const trial = { day: 2, days: 3, endsAt: '2027-01-02T20:00:00Z', extended: false }
    const live = [
      { adoptedStrategyId: 1, trial },
      { adoptedStrategyId: 2, trial },
      { adoptedStrategyId: 3, trial: null },
    ] as StrategyLive[]
    const adopted = [
      part(1, 'TRENDING'),
      part(2, 'RANGING'),
      { id: 3, name: 'Calm Heron', family: 'BREAKOUT' } as AdoptedStrategy,
    ]
    const lines = appTrialLines({ ...none, live, adopted }, now)
    // 20:00 UTC is already the next day in India
    expect(lines.map((l) => [l.name, l.progress, l.answer])).toEqual([
      ['Bold Albatross', 'Day 2 of 3', 'May start 3 Jan'],
    ])
    const late = live.map((l) => (l.trial ? { ...l, trial: { ...l.trial, extended: true } } : l))
    expect(appTrialLines({ ...none, live: late, adopted }, now)[0].progress).toBe(
      'Longer than planned',
    )
  })
})
