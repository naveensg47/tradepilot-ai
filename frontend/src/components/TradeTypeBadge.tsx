import type { TradeType } from '../api/autopilotTypes'
import { TRADE_TYPE_CLASS, TRADE_TYPE_HINTS, TRADE_TYPE_LABELS } from '../lib/tradeTypes'

/**
 * "Scalp", "Intraday" or "Swing" pill for a trade (ADR-0114). Hover (or long press) says what the
 * type means. A type worked out from the candle size of an older trade is marked as such. Renders
 * nothing when the type is unknown.
 */
export function TradeTypeBadge({
  type,
  inferred = false,
}: {
  type: TradeType | null | undefined
  inferred?: boolean
}) {
  if (!type) {
    return null
  }
  const hint = inferred
    ? `${TRADE_TYPE_HINTS[type]} (Worked out from the chart this older trade was made on.)`
    : TRADE_TYPE_HINTS[type]
  return (
    <span
      title={hint}
      data-testid="trade-type"
      className={`rounded-full border px-2 py-0.5 text-xs font-medium ${TRADE_TYPE_CLASS[type]}`}
    >
      {TRADE_TYPE_LABELS[type]}
    </span>
  )
}
