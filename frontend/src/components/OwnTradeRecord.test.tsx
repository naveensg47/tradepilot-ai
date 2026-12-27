import { fireEvent, render, screen, within } from '@testing-library/react'
import { describe, expect, it, vi } from 'vitest'
import type { StrategyRecord } from '../api/researchTypes'
import type { AccountChoice } from '../hooks/useAccountChoice'
import { OwnTradeRecord } from './OwnTradeRecord'

const TESTNET: AccountChoice = { account: 'TESTNET', setAccount: vi.fn(), ready: true }

/** One strategy's record, gold intraday by default. */
function record(over: Partial<StrategyRecord>): StrategyRecord {
  return {
    name: 'Break and retest',
    source: 'AI',
    symbol: 'XAUTUSD',
    style: 'INTRADAY',
    trades: 4,
    wins: 3,
    pnl: 6.4,
    ...over,
  }
}

describe('OwnTradeRecord', () => {
  it('shows wins, trades and money of this trade type only', () => {
    render(
      <OwnTradeRecord
        style="INTRADAY"
        choice={TESTNET}
        records={[
          record({}),
          record({ name: 'Emerald Stork', source: 'ADOPTED', trades: 40, wins: 20, pnl: -2 }),
          record({ name: 'Breakout', style: 'SCALP', trades: 9 }),
          record({ name: 'Old one', style: null, trades: 2 }),
        ]}
      />,
    )
    expect(screen.getByText(/52% won \(23 of 44 trades\)/)).toBeInTheDocument()
    const row = screen.getByRole('row', { name: /Break and retest/ })
    expect(within(row).getByText('75%')).toBeInTheDocument()
    expect(within(row).getByText('3 of 4')).toBeInTheDocument()
    expect(within(row).getByText(/AI's own idea/)).toBeInTheDocument()
    expect(screen.queryByText('Breakout')).not.toBeInTheDocument()
    expect(screen.getByText(/2 older trades have no trade type/)).toBeInTheDocument()
    expect(screen.getByText(/fewer than 30 trades/)).toBeInTheDocument()
  })

  it('says whose trades they are and asks for the other account (ADR-0153)', () => {
    const setAccount = vi.fn()
    render(
      <OwnTradeRecord
        style="SWING"
        records={[]}
        choice={{ account: 'LIVE', setAccount, ready: true }}
      />,
    )
    expect(screen.getByText('No closed swing trades with real money yet.')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Real money', pressed: true })).toBeInTheDocument()
    fireEvent.click(screen.getByRole('button', { name: 'Testnet' }))
    expect(setAccount).toHaveBeenCalledWith('TESTNET')
  })

  it('folds a long list and says when there is nothing yet', () => {
    const many = Array.from({ length: 7 }, (_, i) => record({ name: `Setup ${i}` }))
    const { rerender } = render(<OwnTradeRecord style="INTRADAY" records={many} choice={TESTNET} />)
    expect(screen.queryByText('Setup 6')).not.toBeInTheDocument()
    fireEvent.click(screen.getByRole('button', { name: 'Show all 7' }))
    expect(screen.getByText('Setup 6')).toBeInTheDocument()
    rerender(<OwnTradeRecord style="SWING" records={many} choice={TESTNET} />)
    expect(screen.getByText('No closed swing trades on the testnet yet.')).toBeInTheDocument()
  })
})
