import { Link } from 'react-router'
import type { IndexSummary } from '../../api/indexesTypes'
import { addTallies, DAILY_AIM, signedRupees, wonOf } from '../../lib/indexes'
import { moneyTone } from '../../lib/money'
import { TRADE_TYPE_LABELS, TRADE_TYPES } from '../../lib/tradeTypes'

/** Today's paper trades per type, against how many a day the trader aims for. */
export function TypeCards({ summary }: { summary: IndexSummary }) {
  return (
    <div className="grid gap-4 md:grid-cols-3">
      {TRADE_TYPES.map((type) => {
        const rules = summary.types.filter((t) => t.type === type)
        const today = addTallies(rules.map((t) => t.today))
        const open = rules.reduce((sum, t) => sum + t.open, 0)
        const names = rules.filter((t) => t.on && t.strategy).map((t) => t.strategy)
        return (
          <Link
            key={type}
            to={`/zerodha/trades/${type.toLowerCase()}`}
            aria-label={`${TRADE_TYPE_LABELS[type]} trades`}
            className="surface block space-y-1 p-4 hover:border-slate-600"
          >
            <span className="flex items-baseline justify-between gap-2">
              <span className="font-semibold">{TRADE_TYPE_LABELS[type]}</span>
              <span className={`font-semibold tabular-nums ${moneyTone(today.netRupees)}`}>
                {signedRupees(today.netRupees)}
              </span>
            </span>
            <span className="block text-sm text-slate-300">
              {today.trades ? `${wonOf(today)} today` : 'None ended today'}
              {open > 0 && `, ${open} running`}
            </span>
            <span className="block text-xs text-slate-400">
              {names.length ? names.join(', ') : 'No rule in use'} · you aim for {DAILY_AIM[type]} a
              day
            </span>
          </Link>
        )
      })}
    </div>
  )
}
