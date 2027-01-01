import { errorText } from '../../api/http'
import { leaveLeague, pickStrategy } from '../../api/workshopApi'
import type { LeagueRow, StrategyLeague } from '../../api/workshopTypes'
import { useWorkshopChange } from '../../hooks/useWorkshop'
import { formatDay } from '../../lib/format'
import { candleWord } from '../../lib/research'
import { TRADE_TYPE_LABELS } from '../../lib/tradeTypes'
import {
  leagueFacts,
  luckLine,
  marketName,
  shareOfRisk,
  wholeMoney,
  wonSlice,
} from '../../lib/workshop'
import { AdoptReview } from '../AdoptReview'
import { RCurveChart } from '../RCurveChart'
import { TradeTypeBadge } from '../TradeTypeBadge'
import { PAPER_NOTE } from './paperNote'
import { StrategyWords } from './StrategyWords'

/** One league member: its money now, and on opening it the rules, the luck check and its curve. */
export function LeagueRowItem({
  account,
  league,
  row,
}: {
  account: string
  league: StrategyLeague
  row: LeagueRow
}) {
  const leave = useWorkshopChange(account, () => leaveLeague(account, row.id))
  const use = useWorkshopChange(account, () => pickStrategy(account, row.card.id))
  const market = marketName(league.markets, row.card.market)
  const gain = row.money - league.stake.start
  const tone = gain > 0 ? 'text-emerald-300' : gain < 0 ? 'text-rose-300' : 'text-slate-300'
  return (
    <li aria-label={`${row.card.name}, ${market}`}>
      <details className="strategy-row">
        <summary>
          <span className="min-w-0 grow">
            <span className="flex flex-wrap items-center gap-x-2 gap-y-1">
              <span className="font-medium text-slate-100">{row.card.name}</span>
              <TradeTypeBadge type={row.card.type} />
              {row.trading && (
                <span className="rounded-full bg-sky-500/15 px-2 py-0.5 text-xs text-sky-200">
                  in use
                </span>
              )}
            </span>
            <span className="mt-0.5 block text-xs text-slate-400">
              {market}
              {row.card.kind === row.card.name ? '' : ` · ${row.card.kind}`} ·{' '}
              {candleWord(row.card.candle)} candles
            </span>
          </span>
          <span className="shrink-0 text-right tabular-nums">
            <span className={`block font-semibold ${tone}`}>
              {wholeMoney(row.money, league.stake.currency)}
            </span>
            <span className="block text-xs text-slate-400">{wonSlice(row.result)}</span>
          </span>
        </summary>
        <div className="space-y-4 border-t border-slate-800 p-4 text-sm">
          <StrategyWords card={row.card} />
          <p className="text-slate-300">
            Joined {formatDay(row.joinedAt)}
            {row.leftAt && `, left ${formatDay(row.leftAt)}`}.{' '}
            {row.result.trades > 0 &&
              `${shareOfRisk(row.result.average)} of the money at risk per trade, worst losing stretch ${wholeMoney(row.result.worstDip * league.stake.perTrade, league.stake.currency)}. `}
            {row.leftAt == null && luckLine(row, league)}
          </p>
          {row.curve.length > 1 && <RCurveChart points={row.curve} split={row.joinedAt} />}
          {row.leftAt == null && (
            <div className="flex flex-wrap items-start justify-end gap-3">
              {!row.trading && (
                <button
                  type="button"
                  className="desk-link"
                  disabled={leave.isPending}
                  onClick={() => leave.mutate(undefined)}
                >
                  Take out
                </button>
              )}
              {league.picks && !row.trading && (
                <AdoptReview
                  label="Use"
                  blockedReason={null}
                  inUse={false}
                  facts={leagueFacts(row, league)}
                  target={`${row.card.name} for ${TRADE_TYPE_LABELS[row.card.type].toLowerCase()} trades on ${market}`}
                  pending={use.isPending}
                  error={use.error ? errorText(use.error, 'Could not use it.') : null}
                  onConfirm={() => use.mutate(undefined)}
                  note={PAPER_NOTE}
                />
              )}
            </div>
          )}
          {leave.error && (
            <p role="alert" className="text-sm text-rose-300">
              {errorText(leave.error, 'It could not be taken out.')}
            </p>
          )}
        </div>
      </details>
    </li>
  )
}
