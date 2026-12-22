import { render, screen } from '@testing-library/react'
import { describe, expect, it } from 'vitest'
import type { LevelCall } from '../api/insightsTypes'
import { AiPlanLegend } from './AiPlanLegend'

const call: LevelCall = {
  decisionId: 1,
  madeAt: '2026-12-22T05:00:00Z',
  level: '3640',
  side: 'RESISTANCE',
  expect: 'TURN_BACK',
  target: '3620',
  points: '20',
  reason: 'Buyers are tired.',
  result: 'WAITING',
  settledAt: null,
}
const nothing = { calls: [], moreTrades: 0, price: 3630, unavailable: false, loading: false }

describe('AiPlanLegend', () => {
  it('says the plan in words, with the record of such calls', () => {
    const record = { symbol: 'XAUTUSD', days: 7, right: 5, decided: 9, open: [call], past: [] }
    render(<AiPlanLegend {...nothing} calls={[call]} record={record} tickSize="0.1" />)
    expect(screen.getByText(/If price rises to 3,640.0: turns back, then down/)).toBeVisible()
    expect(screen.getByText(/not when\. Last 7 days: 5 of 9 right/)).toBeVisible()
  })

  it('tells an empty plan from one that could not be refreshed', () => {
    const { rerender } = render(<AiPlanLegend {...nothing} />)
    expect(screen.getByText(/No plan right now/)).toBeVisible()
    rerender(<AiPlanLegend {...nothing} calls={[call]} price={undefined} />)
    expect(screen.getByText(/once the candles have loaded/)).toBeVisible()
    rerender(<AiPlanLegend {...nothing} unavailable />)
    expect(screen.getByRole('alert')).toHaveTextContent('could not be refreshed')
    expect(screen.queryByText(/No plan right now/)).not.toBeInTheDocument()
  })
})
