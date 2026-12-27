import { describe, expect, it } from 'vitest'
import { WITH_RULES } from '../test/ownTrades.fixture'
import { replayLine, replayMeaning, replayNotes, ruleChanges } from './rulesReplay'

describe('rulesReplay', () => {
  it('says what each rule changed, with the settings in the words', () => {
    const lines = ruleChanges(WITH_RULES)
    expect(lines.map((l) => l.change)).toEqual([32, 0, 0, 10, 0, 0])
    expect(lines[0].text).toBe('Risk 3% per trade, position up to 5× your balance')
    expect(lines[3].text).toBe('60 minute break after 2 losses in a row')
    expect(lines[4].text).toBe('At most 1 trade open at once')
  })

  it('compares both results', () => {
    expect(replayLine(WITH_RULES)).toBe(
      'with the rules, over 2 trades, instead of −$52.00 over 3 trades.',
    )
  })

  it('never presents the rules as a way to profit', () => {
    expect(replayMeaning(WITH_RULES)).toContain('Still a loss. That is 2% of the $500.00')
    const outcome = (net: number) => ({
      ...WITH_RULES,
      withRules: { ...WITH_RULES.withRules, net },
    })
    expect(replayMeaning(outcome(5))).toContain('Do not read this as proof')
    expect(replayMeaning(outcome(-60))).toContain('would not have helped')
  })

  it('mentions trades without a stop only when there are some', () => {
    expect(replayNotes(WITH_RULES).join(' ')).toContain('For 1 trade no stop was found')
    expect(replayNotes({ ...WITH_RULES, ownStop: 3 }).join(' ')).not.toContain('no stop was found')
  })
})
