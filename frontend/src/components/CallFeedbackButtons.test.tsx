import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it, vi } from 'vitest'
import * as api from '../api/insightsApi'
import type { CallFeedback } from '../api/insightsTypes'
import { CallFeedbackButtons } from './CallFeedbackButtons'

/** The saved rating the fake backend returns. */
function rated(verdict: 'GOOD' | 'BAD', note: string | null = null): CallFeedback {
  return {
    decisionId: 7,
    symbol: 'XAUTUSD',
    readAt: '2026-12-11T10:00:00Z',
    outcome: 'SIGNAL',
    direction: 'LONG',
    setupType: 'BREAK_RETEST',
    verdict,
    note,
    updatedAt: '2026-12-11T12:00:00Z',
  }
}

/** Renders the buttons for call 7 with a fresh cache. */
function renderButtons(withNote = false) {
  render(
    <QueryClientProvider
      client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}
    >
      <CallFeedbackButtons decisionId={7} withNote={withNote} />
    </QueryClientProvider>,
  )
}

describe('CallFeedbackButtons', () => {
  afterEach(() => vi.restoreAllMocks())

  it('rates a call, and pressing the same thumb again removes the rating', async () => {
    vi.spyOn(api, 'fetchCallFeedback').mockResolvedValue([])
    const save = vi.spyOn(api, 'saveCallFeedback').mockResolvedValue(rated('GOOD'))
    const remove = vi.spyOn(api, 'deleteCallFeedback').mockResolvedValue()
    renderButtons()
    const user = userEvent.setup()

    await user.click(await screen.findByRole('button', { name: 'Good call' }))
    expect(save).toHaveBeenCalledWith(7, 'GOOD', '')
    await waitFor(() =>
      expect(screen.getByRole('button', { name: 'Good call' })).toHaveAttribute(
        'aria-pressed',
        'true',
      ),
    )

    await user.click(screen.getByRole('button', { name: 'Good call' }))
    await waitFor(() => expect(remove).toHaveBeenCalled())
    expect(remove).toHaveBeenCalledWith(7)
    await waitFor(() =>
      expect(screen.getByRole('button', { name: 'Good call' })).toHaveAttribute(
        'aria-pressed',
        'false',
      ),
    )
  })

  it('saves a note with the current verdict', async () => {
    vi.spyOn(api, 'fetchCallFeedback').mockResolvedValue([rated('BAD')])
    const save = vi.spyOn(api, 'saveCallFeedback').mockResolvedValue(rated('BAD', 'Stop too tight'))
    renderButtons(true)
    const user = userEvent.setup()

    await waitFor(() =>
      expect(screen.getByRole('button', { name: 'Bad call' })).toHaveAttribute(
        'aria-pressed',
        'true',
      ),
    )
    await user.type(screen.getByLabelText('Note for the AI'), 'Stop too tight')
    await user.click(screen.getByRole('button', { name: 'Save note' }))
    expect(save).toHaveBeenCalledWith(7, 'BAD', 'Stop too tight')
    expect(
      screen.getByText('Your note goes to the AI at its next read and into tomorrow’s review.'),
    ).toBeInTheDocument()
  })
})
