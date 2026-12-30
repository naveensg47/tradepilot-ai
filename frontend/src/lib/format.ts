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
 * Number of decimal places a tick size allows: "0.5" gives 1, "0.01" gives 2, "1" gives 0.
 *
 * @param tickSize the instrument's minimum price step as a decimal string
 */
export function tickDecimals(tickSize: string): number {
  const fraction = tickSize.trim().split('.')[1] ?? ''
  return fraction.replace(/0+$/, '').length
}

/**
 * Rounds a price to the instrument's tick size and formats it with thousands separators, so a mark
 * price such as "46460.57075073" on a 0.5 tick shows as "46,460.5". Display only: the rounding uses
 * floating point, which is exact enough at these magnitudes, and the stored value never changes.
 * Without a tick size the exact digits are shown, as {@link formatPrice} does.
 *
 * @param value decimal string, or null
 * @param tickSize minimum price step, or undefined while instruments are loading
 * @returns formatted text, or a dash when unknown
 */
export function formatPriceToTick(
  value: string | null | undefined,
  tickSize: string | undefined,
): string {
  const tick = tickSize ? Number(tickSize) : Number.NaN
  if (value == null || !(tick > 0) || Number.isNaN(Number(value))) {
    return formatPrice(value)
  }
  const rounded = Math.round(Number(value) / tick) * tick
  return formatPrice(rounded.toFixed(tickDecimals(tickSize!)))
}

/**
 * Formats a number that is already a float (an indicator value, a percentage) with a fixed number
 * of decimals and thousands separators.
 *
 * @param value the number, or null
 * @param decimals digits after the point
 */
export function formatNumber(value: number | null | undefined, decimals = 2): string {
  if (value == null || !Number.isFinite(value)) {
    return PLACEHOLDER
  }
  return new Intl.NumberFormat('en-US', {
    minimumFractionDigits: decimals,
    maximumFractionDigits: decimals,
  }).format(value)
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
 * A date and time in the short form used across the app, for example "22 Dec, 13:01", in the
 * viewer's time zone. Another year is written out, so an old date is never mistaken for a new one.
 *
 * @param value ISO-8601 time or milliseconds
 * @param nowMillis current time, injectable for tests
 */
export function formatWhen(value: string | number, nowMillis = Date.now()): string {
  const date = new Date(value)
  if (Number.isNaN(date.getTime())) {
    return PLACEHOLDER
  }
  return date.toLocaleString('en-GB', {
    day: 'numeric',
    month: 'short',
    year: date.getFullYear() === new Date(nowMillis).getFullYear() ? undefined : 'numeric',
    hour: '2-digit',
    minute: '2-digit',
  })
}

/**
 * A day in the short form used across the app, for example "2 Dec 2026", in the viewer's time zone.
 *
 * @param value ISO-8601 time or milliseconds
 */
export function formatDay(value: string | number): string {
  const date = new Date(value)
  return Number.isNaN(date.getTime())
    ? PLACEHOLDER
    : date.toLocaleDateString('en-GB', { day: 'numeric', month: 'short', year: 'numeric' })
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

/**
 * Describes how long until an instant, for example "in 25 min"; "now" once it has passed.
 *
 * @param iso ISO-8601 time
 * @param nowMillis current time, injectable for tests
 */
export function formatTimeLeft(iso: string, nowMillis = Date.now()): string {
  const seconds = Math.round((Date.parse(iso) - nowMillis) / 1000)
  if (Number.isNaN(seconds)) {
    return PLACEHOLDER
  }
  if (seconds <= 0) {
    return 'now'
  }
  if (seconds < 60) {
    return `in ${seconds} s`
  }
  if (seconds < 3600) {
    return `in ${Math.floor(seconds / 60)} min`
  }
  return `in ${Math.floor(seconds / 3600)} h ${Math.floor((seconds % 3600) / 60)} min`
}

/**
 * Formats a feed delay for traders: milliseconds below one second, then seconds with one decimal.
 *
 * @param ms delay in milliseconds, or null when unknown
 */
export function formatDelay(ms: number | null): string {
  if (ms == null || Number.isNaN(ms)) {
    return PLACEHOLDER
  }
  if (ms < 1000) {
    return `${Math.round(ms)} ms`
  }
  return `${(ms / 1000).toFixed(1)} s`
}
