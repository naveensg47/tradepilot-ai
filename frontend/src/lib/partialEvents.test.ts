import { expect, it } from 'vitest'
import { noteText } from './liveTrade'
import { stepText } from './trades'

it('distinguishes a target 2 touch from a confirmed partial fill', () => {
  const step = {
    type: 'PARTIAL_EXIT',
    at: new Date(0).toISOString(),
    detail: 'Target 2 (105) reached at 106.',
  }
  expect(stepText(step.type, step.detail)).toBe(step.detail)
  expect(noteText(step)).toBeNull()
  const filled = { ...step, detail: 'Target 2: took 1 of 3 contracts off at 106; 2 stay open.' }
  expect(noteText(filled)).toBe('Target 2 hit, part taken off')
  expect(stepText(filled.type, filled.detail)).toBe(filled.detail)
})

it('does not invent a target or reduction when a partial close was refused', () => {
  const detail = 'Delta refused the partial exit (error); the whole position stays open.'
  expect(stepText('PARTIAL_EXIT', detail)).toBe(detail)
  expect(noteText({ type: 'PARTIAL_EXIT', at: new Date(0).toISOString(), detail })).toBeNull()
})
