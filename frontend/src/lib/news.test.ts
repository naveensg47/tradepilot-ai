import { describe, expect, it } from 'vitest'
import { eventSourceLabel, moodOf, timeUntil } from './news'

describe('moodOf', () => {
  it('uses the provider bands', () => {
    expect(moodOf(10).label).toBe('Extreme fear')
    expect(moodOf(25).label).toBe('Fear')
    expect(moodOf(50).label).toBe('Neutral')
    expect(moodOf(56).label).toBe('Greed')
    expect(moodOf(76).label).toBe('Extreme greed')
  })

  it('gives fear and greed their own tone', () => {
    expect(moodOf(30).tone).toBe('fear')
    expect(moodOf(50).tone).toBe('neutral')
    expect(moodOf(90).tone).toBe('greed')
  })
})

describe('timeUntil', () => {
  const now = Date.parse('2026-12-09T12:00:00Z')

  it('counts down in hours and minutes', () => {
    expect(timeUntil('2026-12-09T14:10:00Z', now)).toBe('in 2 h 10 min')
    expect(timeUntil('2026-12-09T15:00:00Z', now)).toBe('in 3 h')
    expect(timeUntil('2026-12-09T12:25:00Z', now)).toBe('in 25 min')
  })

  it('counts in days from two days on', () => {
    expect(timeUntil('2026-12-11T11:00:00Z', now)).toBe('in 47 h')
    expect(timeUntil('2026-12-12T15:00:00Z', now)).toBe('in 3 days')
  })

  it('says now once the time has come', () => {
    expect(timeUntil('2026-12-09T11:59:00Z', now)).toBe('now')
  })

  it('copes with a bad time', () => {
    expect(timeUntil('soon', now)).toBe('—')
  })
})

describe('eventSourceLabel', () => {
  it('tells automatic events from typed ones', () => {
    expect(eventSourceLabel('FEED')).toBe('Automatic')
    expect(eventSourceLabel('MANUAL')).toBe('Added by you')
  })
})
