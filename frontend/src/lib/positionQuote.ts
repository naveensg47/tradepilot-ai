import type { LivePrices } from '../hooks/useLivePrices'

export function positionQuote(
  live: LivePrices,
  symbol: string,
  now: number,
  openedAt: string | null,
) {
  const row = live.book[symbol]
  const q = row?.ticker
  if (
    live.connection !== 'open' ||
    live.status?.state !== 'CONNECTED' ||
    row?.delayMs == null ||
    !q ||
    q.symbol !== symbol ||
    q.stale
  )
    return null
  const at = Date.parse(q.timestamp ?? '')
  const opened = Date.parse(openedAt ?? '')
  const price = Number(q.lastPrice)
  return Number.isFinite(price) &&
    price > 0 &&
    at >= opened &&
    now - at >= -1000 &&
    now - at <= 15000
    ? price
    : null
}
