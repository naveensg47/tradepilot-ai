import { describe, expect, it } from 'vitest'
import { ApiError } from '../api/http'
import { alertTestProblem, keyProblem } from './problems'

describe('keyProblem (U12)', () => {
  it('tells a refused key apart from an outage and a set-up gap', () => {
    expect(keyProblem(new ApiError(400, 'x', 'Delta refused this key.'))).toMatchObject({
      kind: 'CREDENTIAL',
      text: 'Delta refused this key.',
    })
    expect(keyProblem(new ApiError(0, 'offline')).kind).toBe('OUTAGE')
    expect(keyProblem(new ApiError(503, 'down')).text).toMatch(/not a problem with your key/)
    expect(keyProblem(new TypeError('Failed to fetch')).kind).toBe('OUTAGE')
    expect(keyProblem(new ApiError(409, 'x', 'Saving keys is off')).kind).toBe('SETUP')
  })
})

describe('alertTestProblem (U12)', () => {
  it('separates Telegram refusing from the app being unreachable', () => {
    expect(alertTestProblem(new ApiError(502, 'x', 'Chat not found.')).text).toMatch(
      /^Chat not found\. Check the bot token/,
    )
    expect(alertTestProblem(new ApiError(0, 'x')).kind).toBe('OUTAGE')
    expect(alertTestProblem(new ApiError(409, 'x')).kind).toBe('SETUP')
  })
})
