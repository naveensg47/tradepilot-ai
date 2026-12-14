import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it, vi } from 'vitest'
import * as api from '../api/journalApi'
import { TradeNoteEditor } from './TradeNoteEditor'

describe('TradeNoteEditor', () => {
  afterEach(() => vi.restoreAllMocks())

  it('saves the note with clean tags', async () => {
    const save = vi.spyOn(api, 'saveTradeNote').mockResolvedValue({
      tradeId: 7,
      note: 'Stopped by the CPI spike',
      tags: ['late-entry', 'news'],
      updatedAt: '2026-12-14T08:00:00Z',
    })
    render(
      <QueryClientProvider client={new QueryClient()}>
        <TradeNoteEditor tradeId={7} />
      </QueryClientProvider>,
    )

    await userEvent.type(
      screen.getByRole('textbox', { name: /Your note/ }),
      'Stopped by the CPI spike',
    )
    await userEvent.type(screen.getByRole('textbox', { name: 'Tags' }), 'Late Entry')
    await userEvent.click(screen.getByRole('button', { name: '+ news' }))
    await userEvent.click(screen.getByRole('button', { name: 'Save note' }))

    expect(save).toHaveBeenCalledWith(7, 'Stopped by the CPI spike', ['late-entry', 'news'])
    expect(await screen.findByText('Saved')).toBeTruthy()
  })
})
