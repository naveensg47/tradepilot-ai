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

/** Last-price distances only. A quote cannot establish exchange trigger or fill status. */
export function positionDistances(
  side: 'LONG' | 'SHORT',
  stop: number,
  target: number,
  last: number | null,
) {
  if (last == null || ![last, stop, target].every((n) => Number.isFinite(n) && n > 0)) return null
  const sign = side === 'LONG' ? 1 : -1
  const width = (target - stop) * sign
  if (width <= 0) return null
  const toStop = (last - stop) * sign
  const toTarget = (target - last) * sign
  return { toStop, toTarget, percent: Math.min(100, Math.max(0, 100 * (toStop / width))) }
}
