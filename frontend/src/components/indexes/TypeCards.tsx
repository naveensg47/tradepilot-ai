import { Link } from 'react-router'
import type { IndexSummary } from '../../api/indexesTypes'
import { DAILY_AIM, signedRupees } from '../../lib/indexes'
import { moneyTone } from '../../lib/money'
import { TRADE_TYPE_LABELS } from '../../lib/tradeTypes'

/** Today's paper trades per type, against how many a day the trader aims for. */
export function TypeCards({ summary }: { summary: IndexSummary }) {
  return (
    <div className="grid gap-4 md:grid-cols-3">
      {summary.types.map((t) => (
        <Link
          key={t.type}
          to={`/zerodha/trades/${t.type.toLowerCase()}`}
          aria-label={`${TRADE_TYPE_LABELS[t.type]} trades`}
          className="surface block space-y-1 p-4 hover:border-slate-600"
        >
          <span className="flex items-baseline justify-between gap-2">
            <span className="font-semibold">{TRADE_TYPE_LABELS[t.type]}</span>
            <span className={`font-semibold tabular-nums ${moneyTone(t.today.netRupees)}`}>
              {signedRupees(t.today.netRupees)}
            </span>
          </span>
          <span className="block text-sm text-slate-300">
            {t.today.trades} ended today, {t.today.won} won
          </span>
          <span className="block text-xs text-slate-400">
            {t.on ? t.strategy : 'No rule in use'} · you aim for {DAILY_AIM[t.type]} a day
          </span>
        </Link>
      ))}
    </div>
  )
}
