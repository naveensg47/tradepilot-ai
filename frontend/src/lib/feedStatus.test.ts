import { describe, expect, it } from 'vitest'
import type { FeedStatus } from '../api/types'
import { describeFeed } from './feedStatus'

const status = (state: FeedStatus['state']): FeedStatus => ({
  state,
  since: '2026-12-05T12:00:00Z',
  lastTickAt: null,
  symbols: ['BTCUSD'],
})

describe('describeFeed', () => {
  it('puts the browser-to-backend link first', () => {
    expect(describeFeed(status('CONNECTED'), 'error').label).toBe('Backend unreachable')
    expect(describeFeed(undefined, 'open').label).toBe('Connecting…')
  })

  it('then reports the backend-to-Delta feed', () => {
    expect(describeFeed(status('CONNECTED'), 'open').label).toBe('Prices live')
    expect(describeFeed(status('RECONNECTING'), 'open').label).toBe('Reconnecting to Delta')
    expect(describeFeed(status('STOPPED'), 'open').label).toBe('Feed stopped')
  })
})
