import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen, waitFor } from '@testing-library/react'
import { afterEach, describe, expect, it, vi } from 'vitest'
import type { StrategyBasis, StrategyOrigin } from '../api/strategyTypes'
import * as api from '../api/tradeOpinionApi'
import { TradeOpinionNote } from './TradeOpinionNote'

const GIVEN: api.TradeOpinion = {
  waiting: false,
  givenAt: '2026-12-29T10:01:00Z',
  verdict: 'DISAGREES',
  inFavour: 'The daily trend points up.',
  against: 'Sellers defended 4,010 twice today.',
  watch: 'A close above 4,010.',
  unavailable: null,
}

/** Shows the note of a trade that came from somewhere. */
function show(origin: StrategyOrigin, brief = false) {
  const strategy = { origin } as StrategyBasis
  return render(
    <QueryClientProvider
      client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}
    >
      <TradeOpinionNote decisionId={9} strategy={strategy} brief={brief} />
    </QueryClientProvider>,
  )
}

describe('TradeOpinionNote (ADR-0175)', () => {
  afterEach(() => vi.restoreAllMocks())

  it('shows the verdict, both sides and that the rule decides', async () => {
    const spy = vi.spyOn(api, 'fetchTradeOpinion').mockResolvedValue(GIVEN)
    show('ADOPTED')
    expect(await screen.findByText('Would not take this trade')).toBeInTheDocument()
    expect(screen.getByText('The daily trend points up.')).toBeInTheDocument()
    expect(screen.getByText('Sellers defended 4,010 twice today.')).toBeInTheDocument()
    expect(screen.getByText(/the fixed rule decides the trade/)).toBeInTheDocument()
    expect(spy).toHaveBeenCalledWith(9)
  })

  it('shows only the verdict in a list', async () => {
    vi.spyOn(api, 'fetchTradeOpinion').mockResolvedValue(GIVEN)
    show('FIXED_RULE', true)
    expect(await screen.findByText('Would not take this trade')).toBeInTheDocument()
    expect(screen.queryByText('A close above 4,010.')).not.toBeInTheDocument()
  })

  it('says when the opinion is still to come or could not be given', async () => {
    const none = { ...GIVEN, verdict: null, givenAt: null, inFavour: null, against: null }
    const spy = vi.spyOn(api, 'fetchTradeOpinion').mockResolvedValue({ ...none, waiting: true })
    const first = show('FIXED_RULE')
    expect(await screen.findByText(/being written/)).toBeInTheDocument()
    first.unmount()

    spy.mockResolvedValue({ ...none, unavailable: 'Daily AI budget used' })
    show('FIXED_RULE')
    expect(await screen.findByText(/could not answer. Daily AI budget used/)).toBeInTheDocument()
  })

  it('shows nothing for a rule trade the AI was never asked about', async () => {
    const spy = vi
      .spyOn(api, 'fetchTradeOpinion')
      .mockResolvedValue({ ...GIVEN, verdict: null, givenAt: null })
    const { container } = show('FIXED_RULE')
    await waitFor(() => expect(spy).toHaveBeenCalled())
    expect(container).toBeEmptyDOMElement()
  })

  it("does not ask about the AI's own trades", () => {
    const spy = vi.spyOn(api, 'fetchTradeOpinion')
    expect(show('AI_READ').container).toBeEmptyDOMElement()
    expect(spy).not.toHaveBeenCalled()
  })
})
