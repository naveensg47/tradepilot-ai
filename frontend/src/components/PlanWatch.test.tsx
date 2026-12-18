import { render, screen } from '@testing-library/react'
import { expect, it } from 'vitest'
import type { ReadyTrade } from '../api/insightsTypes'
import type { LivePrices } from '../hooks/useLivePrices'
import { PlanWatch, PlanDetails } from './PlanWatch'
import { RangeStrip } from './RangeStrip'

const time = new Date().toISOString()
const trade: ReadyTrade = {
  id: 1,
  symbol: 'XAUTUSD',
  direction: 'SHORT',
  setupType: 'RETEST',
  conviction: 4,
  triggerPrice: '4035',
  stopPrice: '4041',
  target1: '4027',
  target2: '0',
  target3: '0',
  reason: 'Rejection',
  createdAt: time,
  expiresAt: new Date(Date.now() + 600000).toISOString(),
  sourceDecisionId: 3,
  context: {
    triggerSense: 'AT_OR_ABOVE',
    priceAtArming: '4030',
    chaseBoundary: '4032.33333333',
    costPoints: '3',
    targetFloor: '6',
    netTargetPoints: '5',
    netRiskReward: '0.56',
  },
}
function live(markPrice: string | null = '4033', timestamp = time): LivePrices {
  return {
    book: {
      XAUTUSD: {
        ticker: {
          symbol: 'XAUTUSD',
          markPrice,
          lastPrice: '4036',
          bestBid: null,
          bestAsk: null,
          volume24h: null,
          timestamp,
          stale: false,
        },
        direction: 'flat',
        changeCount: 1,
        delayMs: 1,
      },
    },
    connection: 'open',
    status: { state: 'CONNECTED', since: time, lastTickAt: time, symbols: ['XAUTUSD'] },
    loadError: null,
  }
}
it('tracks a short retest from below using mark before last', () => {
  render(
    <>
      <PlanWatch trade={trade} live={live()} />
      <PlanDetails trade={trade} />
    </>,
  )
  expect(screen.getByText(/Trigger ≥/, { selector: 'strong' })).toBeInTheDocument()
  expect(screen.getByText(/2 pts away · Mark/)).toBeInTheDocument()
  expect(screen.getByText(/Net to TP1 5 pts/)).toBeInTheDocument()
})
it('separates price observations from execution', () => {
  const view = render(<PlanWatch trade={trade} live={live(null)} />)
  expect(screen.getByText(/Level reached/)).toBeInTheDocument()
  view.rerender(<PlanWatch trade={trade} live={live('4042')} />)
  expect(screen.getByText(/Stop reached/)).toBeInTheDocument()
})
it('suppresses distances on old or disconnected quotes and expired plans', () => {
  const view = render(<PlanWatch trade={trade} live={live('4033', new Date(0).toISOString())} />)
  expect(screen.getByText(/Quote stale/)).toBeInTheDocument()
  view.rerender(<PlanWatch trade={trade} live={{ ...live(), connection: 'error' }} />)
  expect(screen.getByText(/Live quote unavailable/)).toBeInTheDocument()
  view.rerender(
    <PlanWatch trade={{ ...trade, expiresAt: new Date(0).toISOString() }} live={live()} />,
  )
  expect(screen.getByText(/Expired/)).toBeInTheDocument()
  expect(screen.queryByText(/pts away/)).toBeNull()
})
it('labels incomplete and historical range snapshots', () => {
  const view = render(<RangeStrip range={null} />)
  expect(screen.getByText(/comparison unavailable/)).toBeInTheDocument()
  view.rerender(
    <RangeStrip
      range={{
        closedAt: new Date(0).toISOString(),
        close: '11',
        high: '12',
        low: '10',
        state: 'FAILED_BREAK_LOW',
        rangeMultiple: '2.00',
      }}
    />,
  )
  expect(screen.getByText('Low rejected')).toBeInTheDocument()
  expect(screen.getByText(/Latest close unconfirmed/)).toBeInTheDocument()
})
