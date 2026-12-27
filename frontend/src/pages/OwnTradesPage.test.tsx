import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { ApiError, requestJson } from '../api/http'
import { OWN_TRADES } from '../test/ownTrades.fixture'
import { OwnTradesPage } from './OwnTradesPage'

vi.mock('../api/http', async (original) => {
  const real = await original<typeof import('../api/http')>()
  const send = vi.fn()
  return { ...real, requestJson: send, getAuthJson: (path: string) => send(path) }
})
const request = vi.mocked(requestJson)

/** Shows the page. */
function open() {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  render(
    <QueryClientProvider client={client}>
      <MemoryRouter>
        <OwnTradesPage />
      </MemoryRouter>
    </QueryClientProvider>,
  )
}

/** A CSV as the browser hands it over. */
const csv = (name: string, text: string) => new File([text], name, { type: 'text/csv' })

describe('OwnTradesPage', () => {
  beforeEach(() => request.mockReset())

  it('uploads the text of the files, never their names, and shows the habits', async () => {
    request.mockResolvedValueOnce(undefined).mockResolvedValueOnce(OWN_TRADES)
    open()
    const input = await screen.findByLabelText('Choose files')
    await userEvent.upload(input, [csv('Fill_31.csv', 'fills'), csv('Asset_31.csv', 'assets')])

    const costly = await screen.findByRole('region', { name: 'What cost you the most' })
    expect(within(costly).getByText('Back in within 15 minutes of a loss')).toBeInTheDocument()
    expect(within(costly).getByText('$60.00')).toBeInTheDocument()
    expect(request).toHaveBeenLastCalledWith('/api/v1/journal/own-trades', {
      method: 'POST',
      auth: true,
      body: { files: ['fills', 'assets'] },
    })
  })

  it('shows why a file was refused and keeps the report', async () => {
    request
      .mockResolvedValueOnce(OWN_TRADES)
      .mockRejectedValueOnce(new ApiError(400, 'failed', 'One of the files is empty.'))
    open()
    await screen.findByText('−$52.00', { selector: 'span' })
    await userEvent.upload(screen.getByLabelText('Choose files'), csv('a.csv', ' '))

    expect(await screen.findByRole('alert')).toHaveTextContent('One of the files is empty.')
    expect(screen.getByRole('region', { name: 'Every trade' })).toBeInTheDocument()
  })

  it('switches the split and says which file is missing', async () => {
    request.mockResolvedValueOnce(OWN_TRADES)
    open()
    await userEvent.click(await screen.findByRole('button', { name: 'Buys and sells' }))
    expect(screen.getByRole('row', { name: /Buys 2 0%/ })).toBeInTheDocument()

    await userEvent.click(screen.getByRole('button', { name: 'Size' }))
    expect(screen.getByText('Add Asset History to see this.')).toBeInTheDocument()
  })

  it('deletes only after a second press', async () => {
    request.mockResolvedValueOnce(OWN_TRADES).mockResolvedValueOnce(undefined)
    open()
    await userEvent.click(await screen.findByRole('button', { name: 'Delete my files' }))
    expect(request).toHaveBeenCalledTimes(1)
    await userEvent.click(screen.getByRole('button', { name: 'Delete' }))

    expect(await screen.findByText('How to get these files')).toBeVisible()
    expect(screen.queryByRole('region', { name: 'Every trade' })).not.toBeInTheDocument()
    expect(request).toHaveBeenLastCalledWith('/api/v1/journal/own-trades', {
      method: 'DELETE',
      auth: true,
    })
  })
})
