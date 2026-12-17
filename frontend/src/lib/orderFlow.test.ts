import { describe, expect, it } from 'vitest'
import type { OrderFlow } from '../api/types'
import { controlLabel, controlTone, effectLine, windowLine } from './orderFlow'

const flow = (control: OrderFlow['control'], buy = 64): OrderFlow => ({
  symbol: 'BTCUSD',
  buyPercent: buy,
  sellPercent: 100 - buy,
  buyVolume: '6400',
  sellVolume: '3600',
  trades: 1412,
  windowSeconds: 180,
  control,
  controlPercent: 60,
  at: '2026-12-17T09:00:00Z',
})

describe('order flow wording', () => {
  it('names the side in control and what waits because of it', () => {
    expect(controlLabel(flow('BUYERS'))).toBe('Buyers in control')
    expect(controlTone(flow('BUYERS'))).toContain('emerald')
    expect(effectLine(flow('SELLERS', 30))).toBe(
      'New buys wait while sellers push. Sells can go in.',
    )
  })

  it('says nothing waits when the flow is balanced or quiet', () => {
    expect(effectLine(flow('BALANCED', 52))).toContain('nothing waits')
    expect(effectLine(flow('TOO_QUIET'))).toContain('last 3 minutes')
    expect(controlLabel(flow('TOO_QUIET'))).toBe('Too quiet to call')
  })

  it('shows the window and the trade count', () => {
    expect(windowLine(flow('BUYERS'))).toBe('Last 3 minutes of real-market trading, 1,412 trades')
  })
})
