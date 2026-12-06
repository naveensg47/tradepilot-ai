/**
 * Display helpers. Prices arrive as exact decimal strings; these functions format the text
 * directly where possible so no floating-point rounding is introduced.
 */

const PLACEHOLDER = '—'

/**
 * Adds thousands separators to a decimal string and keeps its exact digits:
 * "67000.5" becomes "67,000.5".
 *
 * @param value decimal string, or null
 * @returns formatted text, or a dash when unknown
 */
export function formatPrice(value: string | null | undefined): string {
  if (value == null || value.trim() === '' || Number.isNaN(Number(value))) {
    return PLACEHOLDER
  }
  const [integer, fraction] = value.trim().split('.')
  const sign = integer.startsWith('-') ? '-' : ''
  const digits = integer.replace('-', '').replace(/\B(?=(\d{3})+(?!\d))/g, ',')
  return fraction ? `${sign}${digits}.${fraction}` : `${sign}${digits}`
}

/**
 * Formats a large quantity compactly, for example "1.5K". Display only, so float maths is fine.
 *
 * @param value decimal string, or null
 */
export function formatCompact(value: string | null | undefined): string {
  if (value == null || Number.isNaN(Number(value))) {
    return PLACEHOLDER
  }
  return new Intl.NumberFormat('en-US', { notation: 'compact', maximumFractionDigits: 2 }).format(
    Number(value),
  )
}

/**
 * Difference between best ask and best bid, rounded to 8 decimals for display.
 *
 * @param bid best bid
 * @param ask best ask
 */
export function formatSpread(bid: string | null, ask: string | null): string {
  if (bid == null || ask == null) {
    return PLACEHOLDER
  }
  const spread = Number(ask) - Number(bid)
  return Number.isFinite(spread) ? String(Number(spread.toFixed(8))) : PLACEHOLDER
}

/**
 * Describes how long ago an instant was, for example "4 s ago".
 *
 * @param iso ISO-8601 time, or null
 * @param nowMillis current time, injectable for tests
 */
export function formatAge(iso: string | null, nowMillis = Date.now()): string {
  if (!iso) {
    return PLACEHOLDER
  }
  const seconds = Math.max(0, Math.round((nowMillis - Date.parse(iso)) / 1000))
  if (Number.isNaN(seconds)) {
    return PLACEHOLDER
  }
  if (seconds < 60) {
    return `${seconds} s ago`
  }
  if (seconds < 3600) {
    return `${Math.floor(seconds / 60)} min ago`
  }
  return `${Math.floor(seconds / 3600)} h ago`
}
