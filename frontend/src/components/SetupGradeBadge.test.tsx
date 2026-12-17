import { render, screen } from '@testing-library/react'
import { describe, expect, it } from 'vitest'
import { SetupGradeBadge } from './SetupGradeBadge'

describe('SetupGradeBadge', () => {
  it('shows the grade with the risk the trade actually used', () => {
    const { rerender } = render(<SetupGradeBadge grade="A_PLUS" riskPct="3" />)
    expect(screen.getByText('A+ setup · 3% risk')).toHaveAttribute(
      'title',
      expect.stringContaining('A+'),
    )

    rerender(<SetupGradeBadge grade="STANDARD" riskPct="0.75" />)
    expect(screen.getByText('Weaker setup · 0.75% risk')).toBeInTheDocument()
  })

  // IR-08 / S00-N02: a configured share other than half must not be shown as "half size".
  it('never claims half or full size from the grade alone', () => {
    const { rerender } = render(<SetupGradeBadge grade="STANDARD" riskPct="2.25" />)
    expect(screen.queryByText(/half size/i)).toBeNull()
    expect(screen.getByText('Weaker setup · 2.25% risk')).toBeInTheDocument()

    rerender(<SetupGradeBadge grade="A_PLUS" />)
    expect(screen.queryByText(/full size/i)).toBeNull()
    expect(screen.getByText('A+ setup')).toBeInTheDocument()
  })

  it('shows nothing for trades made before setup grades', () => {
    const { container } = render(<SetupGradeBadge grade={null} />)
    expect(container).toBeEmptyDOMElement()
  })

  // IR-08 / S00-N01: grading off is sent as no grade and must not read as A+.
  it('shows nothing when grading was off', () => {
    const { container } = render(<SetupGradeBadge grade={undefined} riskPct="3" />)
    expect(container).toBeEmptyDOMElement()
    const { container: unknown } = render(<SetupGradeBadge grade="UNGRADED" riskPct="3" />)
    expect(unknown).toBeEmptyDOMElement()
  })
})
