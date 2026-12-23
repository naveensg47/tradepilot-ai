import { describe, expect, it } from 'vitest'
import type { LevelCall, ReadyTrade } from '../api/insightsTypes'
import { questionsLeftLine, suggestedQuestions } from './askAi'

const call = { level: '3640', expect: 'TURN_BACK' } as LevelCall
const trade = { triggerPrice: '3638' } as ReadyTrade
const plain = (p: string) => p

describe('suggestedQuestions', () => {
  it('asks about what the chart shows, the open trade first', () => {
    expect(suggestedQuestions(true, trade, [call], plain)).toEqual([
      'Is my open trade still a good idea?',
      'Why wait for 3638?',
      'What if 3640 breaks?',
    ])
  })

  it('asks what happens if a level expected to break holds', () => {
    expect(suggestedQuestions(false, undefined, [{ ...call, expect: 'BREAK' }], plain)[0]).toBe(
      'What if 3640 holds?',
    )
  })

  it('still offers questions without a plan', () => {
    expect(suggestedQuestions(false, undefined, [], plain)).toEqual([
      'What would prove you wrong?',
      'What should I watch next?',
    ])
  })
})

describe('questionsLeftLine', () => {
  it('counts in words', () => {
    expect(questionsLeftLine(1)).toBe('About 1 question left today.')
    expect(questionsLeftLine(12)).toBe('About 12 questions left today.')
    expect(questionsLeftLine(0)).toContain('used up')
  })
})
