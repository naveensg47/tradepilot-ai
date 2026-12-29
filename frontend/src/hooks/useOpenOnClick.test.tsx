import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter, useLocation } from 'react-router'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { useOpenOnClick } from './useOpenOnClick'

/** A row with a button of its own, and the address the app is at. */
function Row() {
  const openOnClick = useOpenOnClick()
  return (
    <>
      <div {...openOnClick('/positions/45')}>
        <span>Bitcoin</span>
        <button type="button">Close trade</button>
      </div>
      <output>{useLocation().pathname}</output>
    </>
  )
}

describe('useOpenOnClick (ADR-0171)', () => {
  afterEach(() => vi.restoreAllMocks())

  it('opens the page from anywhere on the row', async () => {
    render(<Row />, { wrapper: MemoryRouter })
    await userEvent.click(screen.getByText('Bitcoin'))
    expect(screen.getByRole('status')).toHaveTextContent('/positions/45')
  })

  it('leaves the buttons inside the row alone', async () => {
    render(<Row />, { wrapper: MemoryRouter })
    await userEvent.click(screen.getByRole('button', { name: 'Close trade' }))
    expect(screen.getByRole('status')).toHaveTextContent(/^\/$/)
  })

  it('opens a new tab with Ctrl held, like a link', async () => {
    const tab = vi.spyOn(window, 'open').mockReturnValue(null)
    render(<Row />, { wrapper: MemoryRouter })
    const user = userEvent.setup()
    await user.keyboard('{Control>}')
    await user.click(screen.getByText('Bitcoin'))
    expect(tab).toHaveBeenCalledWith('/positions/45', '_blank', 'noopener')
    expect(screen.getByRole('status')).toHaveTextContent(/^\/$/)
  })
})
