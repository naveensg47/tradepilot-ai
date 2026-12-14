import { getAuthJson, requestJson } from './http'

const JOURNAL_API = '/api/v1/journal'

/** The trader's note on a trade (ADR-0056); mirrors the backend's TradeNote. */
export interface TradeNote {
  tradeId: number
  note: string
  tags: string[]
  updatedAt: string
}

/**
 * Notes on several trades, for the Trades list.
 *
 * @param tradeIds trade ids (at most 200)
 */
export function fetchTradeNotes(tradeIds: readonly number[]): Promise<TradeNote[]> {
  if (tradeIds.length === 0) return Promise.resolve([])
  return getAuthJson<TradeNote[]>(`${JOURNAL_API}/notes?tradeIds=${tradeIds.join(',')}`)
}

/**
 * Saves the note on a trade. An empty note with no tags removes it (the server answers 204).
 *
 * @param tradeId the trade
 * @param note the trader's words
 * @param tags short labels
 * @returns the saved note, or undefined when it was removed
 */
export function saveTradeNote(
  tradeId: number,
  note: string,
  tags: readonly string[],
): Promise<TradeNote | undefined> {
  return requestJson<TradeNote | undefined>(`${JOURNAL_API}/trades/${tradeId}/note`, {
    method: 'PUT',
    auth: true,
    body: { note, tags },
  })
}
