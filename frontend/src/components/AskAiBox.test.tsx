import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it, vi } from 'vitest'
import * as api from '../api/askApi'
import type { AskedQuestion, AskState } from '../api/askApi'
import { ApiError } from '../api/http'
import { AskAiBox } from './AskAiBox'

const asked = (over: Partial<AskedQuestion>): AskedQuestion => ({
  askedAt: '2026-12-22T10:00:00Z',
  price: '3631.5',
  question: 'Why wait for 3638?',
  answer: 'Sellers came back there twice today.',
  changesMind: 'A close above 3642.',
  ...over,
})

const state = (over: Partial<AskState> = {}): AskState => ({
  enabled: true,
  questionsLeft: 12,
  maxLength: 300,
  conversation: [],
  ...over,
})

/** Renders the box with a fresh query cache. */
function renderBox() {
  return render(
    <QueryClientProvider
      client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}
    >
      <AskAiBox symbol="XAUTUSD" tickSize="0.1" suggestions={['What would prove you wrong?']} />
    </QueryClientProvider>,
  )
}

describe('AskAiBox', () => {
  afterEach(() => vi.restoreAllMocks())

  it('sends a typed question and shows the answer', async () => {
    const answer = asked({ question: 'Why not buy?', answer: 'The hourly chart points down.' })
    vi.spyOn(api, 'fetchQuestions')
      .mockResolvedValueOnce(state())
      .mockResolvedValue(state({ questionsLeft: 11, conversation: [answer] }))
    const ask = vi.spyOn(api, 'askQuestion').mockResolvedValue(answer)
    renderBox()
    expect(await screen.findByText('About 12 questions left today.')).toBeVisible()
    await userEvent.type(screen.getByLabelText('Your question'), '  Why not buy? ')
    await userEvent.click(screen.getByRole('button', { name: 'Ask' }))
    expect(ask).toHaveBeenCalledWith('XAUTUSD', 'Why not buy?')
    expect(await screen.findByText('The hourly chart points down.')).toBeVisible()
    expect(screen.getByText('A close above 3642.')).toBeVisible()
    expect(screen.getByLabelText('Your question')).toHaveValue('')
    expect(await screen.findByText('About 11 questions left today.')).toBeVisible()
  })

  it('asks a ready-made question on one tap and cannot pay twice while waiting', async () => {
    vi.spyOn(api, 'fetchQuestions').mockResolvedValue(state())
    const ask = vi.spyOn(api, 'askQuestion').mockReturnValue(new Promise(() => {}))
    renderBox()
    await screen.findByText(/questions left/)
    const tap = screen.getByRole('button', { name: 'What would prove you wrong?' })
    await userEvent.click(tap)
    expect(await screen.findByText(/Reading the chart/)).toBeVisible()
    expect(tap).toBeDisabled()
    await userEvent.click(tap)
    expect(ask).toHaveBeenCalledTimes(1)
  })

  it('folds older questions and shows the newest', async () => {
    vi.spyOn(api, 'fetchQuestions').mockResolvedValue(
      state({
        conversation: [
          asked({ question: 'First?', askedAt: '2026-12-22T09:00:00Z' }),
          asked({ question: 'Second?' }),
        ],
      }),
    )
    renderBox()
    expect(await screen.findByText('Second?')).toBeVisible()
    expect(screen.getByText('Earlier questions (1)')).toBeVisible()
    expect(screen.getByText('First?')).not.toBeVisible()
  })

  it('keeps the question and says why when the AI cannot answer', async () => {
    vi.spyOn(api, 'fetchQuestions').mockResolvedValue(state())
    vi.spyOn(api, 'askQuestion').mockRejectedValue(
      new ApiError(503, 'failed', 'The AI could not answer: Claude request failed.'),
    )
    renderBox()
    await screen.findByText(/questions left/)
    await userEvent.type(screen.getByLabelText('Your question'), 'Why?')
    await userEvent.click(screen.getByRole('button', { name: 'Ask' }))
    expect(await screen.findByRole('alert')).toHaveTextContent('The AI could not answer')
    expect(screen.getByLabelText('Your question')).toHaveValue('Why?')
  })

  it('stops asking when the money for questions is used up', async () => {
    vi.spyOn(api, 'fetchQuestions').mockResolvedValue(state({ questionsLeft: 0 }))
    renderBox()
    expect(await screen.findByText(/used up/)).toBeVisible()
    await userEvent.type(screen.getByLabelText('Your question'), 'Why?')
    expect(screen.getByRole('button', { name: 'Ask' })).toBeDisabled()
  })

  it('is hidden for another account and on an older server', async () => {
    const load = vi.spyOn(api, 'fetchQuestions').mockRejectedValue(new ApiError(403, 'no'))
    const { container } = renderBox()
    await waitFor(() => expect(load).toHaveBeenCalled())
    await waitFor(() => expect(container).toBeEmptyDOMElement())
  })
})
