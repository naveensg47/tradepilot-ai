import { Link } from 'react-router'
import type { Trade } from '../api/autopilotTypes'
import { formatPriceToTick } from '../lib/format'
import { liveTradeLevels } from '../lib/liveTrade'
import { planLine, tradeHeadline } from '../lib/trades'
import { TradeTypeBadge } from './TradeTypeBadge'

/**
 * The live trades above the Instrument chart (ADR-0033, ADR-0114): one line per waiting or open
 * trade with its type, entry, SL and TP1-TP3 as drawn on the chart, and what the trade manager
 * does next.
 */
export function LiveTradesStrip({
  trades,
  tickSize,
  now,
}: {
  trades: readonly Trade[]
  tickSize?: string
  now: number
}) {
  if (trades.length === 0) {
    return null
  }
  return (
    <ul
      className="space-y-1 rounded-lg border border-sky-500/40 bg-sky-500/10 px-3 py-2 text-sm text-sky-100"
      data-testid="live-trade"
      aria-label={trades.length === 1 ? 'Live trade' : `${trades.length} live trades`}
    >
      {trades.map((t) => (
        <li key={t.id} className="flex flex-wrap items-center gap-x-2 gap-y-1">
          <TradeTypeBadge type={t.tradeType} inferred={t.tradeTypeInferred} />
          <span className="font-semibold">
            {trades.length > 1 ? `#${t.id} ` : 'Live trade: '}
            {tradeHeadline(t)}
          </span>
          <span className="tabular-nums text-sky-200/90">
            {liveTradeLevels(t)
              .map((l) => `${shortTitle(l.title)} ${formatPriceToTick(String(l.price), tickSize)}`)
              .join(' · ')}
          </span>
          {t.strategy && (
            <span title={t.strategy.meaning} className="text-sky-100/80">
              Strategy: {t.strategy.name}
            </span>
          )}
          <span className="text-sky-100/80">
            {planLine(t, now) ??
              (t.status === 'WAITING_FOR_ENTRY' ? 'Waiting for the entry price.' : '')}
          </span>
          <Link to="/positions" className="underline">
            Manage
          </Link>
          <Link to={`/insights/${t.decisionId}`} className="underline">
            Why
          </Link>
        </li>
      ))}
    </ul>
  )
}

/** The line title without the type in front ("Swing TP1" to "TP1"); the badge shows the type. */
function shortTitle(title: string): string {
  return title.replace(/^(Scalp|Intraday|Swing) /, '')
}
