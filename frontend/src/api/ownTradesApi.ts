import { getAuthJson, requestJson } from './http'
import type { OwnTradesReport } from './ownTradesTypes'

const OWN_TRADES_API = '/api/v1/journal/own-trades'

/** Query key of the report. */
export const OWN_TRADES_KEY = ['journal', 'own-trades'] as const

/** The report on files uploaded earlier (ADR-0160), or null when there are none. */
export async function fetchOwnTrades(): Promise<OwnTradesReport | null> {
  return (await getAuthJson<OwnTradesReport | undefined>(OWN_TRADES_API)) ?? null
}

/**
 * Uploads history files and returns the new report. Only their text is sent, not their names: Delta
 * puts the account number in the name.
 *
 * @param files one to three CSV files from Delta
 */
export async function uploadOwnTrades(files: readonly File[]): Promise<OwnTradesReport> {
  const texts = await Promise.all(files.map((file) => file.text()))
  return requestJson<OwnTradesReport>(OWN_TRADES_API, {
    method: 'POST',
    auth: true,
    body: { files: texts },
  })
}

/** Deletes the uploaded files. */
export function deleteOwnTrades(): Promise<void> {
  return requestJson<void>(OWN_TRADES_API, { method: 'DELETE', auth: true })
}
