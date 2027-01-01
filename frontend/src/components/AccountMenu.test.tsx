import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router'
import { expect, it, vi } from 'vitest'
import { AccountMenu } from './AccountMenu'

it('keeps Sign out behind the account button and closes on Escape', async () => {
  const signOut = vi.fn()
  const user = userEvent.setup()
  render(
    <MemoryRouter>
      <AccountMenu
        securityPage="/settings/security"
        email="trader@example.com"
        onSignOut={signOut}
      />
    </MemoryRouter>,
  )
  expect(screen.queryByRole('button', { name: 'Sign out' })).toBeNull()

  await user.click(screen.getByRole('button', { name: 'Account' }))
  expect(screen.getByText('trader@example.com')).toBeInTheDocument()
  await user.keyboard('{Escape}')
  expect(screen.queryByRole('button', { name: 'Sign out' })).toBeNull()
  expect(screen.getByRole('button', { name: 'Account' })).toHaveFocus()

  await user.click(screen.getByRole('button', { name: 'Account' }))
  await user.click(screen.getByRole('button', { name: 'Sign out' }))
  expect(signOut).toHaveBeenCalledOnce()
})
