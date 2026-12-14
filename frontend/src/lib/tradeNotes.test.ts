import { describe, expect, it } from 'vitest'
import { parseTags } from './tradeNotes'

describe('parseTags', () => {
  it('cleans and de-duplicates like the server', () => {
    expect(parseTags(' News, late entry ,news,, ')).toEqual(['news', 'late-entry'])
    expect(parseTags('')).toEqual([])
  })
})
