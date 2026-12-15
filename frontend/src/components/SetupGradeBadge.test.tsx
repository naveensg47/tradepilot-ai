import { render, screen } from '@testing-library/react'
import { describe, expect, it } from 'vitest'
import { SetupGradeBadge } from './SetupGradeBadge'

describe('SetupGradeBadge', () => {
  it('shows full size for an A+ setup and half size for a weaker one', () => {
    const { rerender } = render(<SetupGradeBadge grade="A_PLUS" />)
    expect(screen.getByText('A+ · full size')).toHaveAttribute(
      'title',
      expect.stringContaining('A+'),
    )

    rerender(<SetupGradeBadge grade="STANDARD" />)
    expect(screen.getByText('Half size')).toBeInTheDocument()
  })

  it('shows nothing for trades made before setup grades', () => {
    const { container } = render(<SetupGradeBadge grade={null} />)
    expect(container).toBeEmptyDOMElement()
  })
})
