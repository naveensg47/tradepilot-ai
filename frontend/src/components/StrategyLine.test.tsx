import { render, screen } from '@testing-library/react'
import { expect, it } from 'vitest'
import type { StrategyBasis } from '../api/strategyTypes'
import { StrategyLine } from './StrategyLine'

const basis: StrategyBasis = {
  code: 'BREAK_RETEST',
  name: 'Break and retest',
  meaning: 'Price breaks a key level, comes back to it, and the level holds from the other side.',
  origin: 'AI_READ',
  originText: 'AI market read',
  reason: 'Buying: the old ceiling now holds as a floor.',
}

it('names the strategy, where it came from and why', () => {
  render(<StrategyLine strategy={basis} reason explain />)
  expect(screen.getByTestId('strategy')).toHaveTextContent(
    'Strategy: Break and retest · AI market read',
  )
  expect(screen.getByText(basis.meaning)).toBeInTheDocument()
  expect(screen.getByText('Why: Buying: the old ceiling now holds as a floor.')).toBeInTheDocument()
})

it('keeps the meaning on hover and leaves the reason out unless asked', () => {
  render(<StrategyLine strategy={basis} />)
  expect(screen.getByText('Break and retest')).toHaveAttribute('title', basis.meaning)
  expect(screen.queryByText(/^Why:/)).not.toBeInTheDocument()
})

it('shows nothing when the strategy is unknown', () => {
  const { container } = render(<StrategyLine strategy={null} />)
  expect(container).toBeEmptyDOMElement()
})
