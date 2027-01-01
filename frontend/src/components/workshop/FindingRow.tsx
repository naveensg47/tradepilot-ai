import { errorText } from '../../api/http'
import { joinLeague, pickStrategy } from '../../api/workshopApi'
import type { StrategyFinding } from '../../api/workshopTypes'
import { useWorkshopChange } from '../../hooks/useWorkshop'
import { formatDay } from '../../lib/format'
import { candleWord, VERDICT_CLASS, VERDICT_LABELS } from '../../lib/research'
import { TRADE_TYPE_LABELS } from '../../lib/tradeTypes'
import { findingFacts, shareOfRisk, wonSlice, WORKSHOP_CHECKS } from '../../lib/workshop'
import { AdoptReview } from '../AdoptReview'
import { CheckList } from '../CheckList'
import { RCurveChart } from '../RCurveChart'
import { PAPER_NOTE } from './paperNote'
import { StrategyWords } from './StrategyWords'

/** Props of {@link FindingRow}. */
interface FindingRowProps {
  account: string
  finding: StrategyFinding
  marketName: string
  /** Already plays in the league. */
  inLeague: boolean
}

/**
 * One found strategy as a line with its result on prices it was not chosen on. Opening it shows its
 * rules, the checks, its running result, and the buttons to use it or let it play in the league.
 */
export function FindingRow({ account, finding: f, marketName, inLeague }: FindingRowProps) {
  const use = useWorkshopChange(account, () => pickStrategy(account, f.card.id))
  const join = useWorkshopChange(account, () => joinLeague(account, f.card.id))
  return (
    <li aria-label={f.card.name}>
      <details className="strategy-row">
        <summary>
          <span className="min-w-0 grow">
            <span className="flex flex-wrap items-center gap-x-2 gap-y-1">
              <span className="font-medium text-slate-100">{f.card.name}</span>
              {f.verdict === 'HELD_UP' && (
                <span
                  className={`rounded-full px-2 py-0.5 text-xs ring-1 ${VERDICT_CLASS.HELD_UP}`}
                >
                  {VERDICT_LABELS.HELD_UP}
                </span>
              )}
            </span>
            <span className="mt-0.5 block text-xs text-slate-400">
              {f.card.kind} · {candleWord(f.card.candle)} candles
            </span>
          </span>
          <span className="shrink-0 text-right">
            <span
              className={`block font-semibold tabular-nums ${
                f.unseen.average > 0 ? 'text-emerald-300' : 'text-rose-300'
              }`}
            >
              {shareOfRisk(f.unseen.average)}
            </span>
            <span className="block text-xs text-slate-400">{wonSlice(f.unseen)}</span>
          </span>
        </summary>
        <div className="space-y-4 border-t border-slate-800 p-4 text-sm">
          <StrategyWords card={f.card} />
          <CheckList checks={f.checks} labels={WORKSHOP_CHECKS} />
          {f.curve.length > 1 && (
            <div>
              <RCurveChart points={f.curve} split={f.split} />
              <p className="text-xs text-slate-400">
                Running result in times the money at risk. Grey: {formatDay(f.from)} to{' '}
                {formatDay(f.split)}, used to choose it. Colour: newer prices.
              </p>
            </div>
          )}
          <div className="flex flex-wrap items-start justify-end gap-3">
            {inLeague ? (
              <span className="py-1.5 text-xs text-slate-400">Plays in the league</span>
            ) : (
              <button
                type="button"
                className="desk-link"
                disabled={join.isPending}
                onClick={() => join.mutate(undefined)}
              >
                Let it play in the league
              </button>
            )}
            <AdoptReview
              label="Use"
              blockedReason={
                f.verdict === 'FAILED'
                  ? 'It lost money on newer prices, so it cannot be used.'
                  : null
              }
              inUse={false}
              facts={findingFacts(f)}
              target={`${f.card.name} for ${TRADE_TYPE_LABELS[f.card.type].toLowerCase()} trades on ${marketName}`}
              pending={use.isPending}
              error={use.error ? errorText(use.error, 'Could not use it.') : null}
              onConfirm={() => use.mutate(undefined)}
              note={PAPER_NOTE}
            />
          </div>
          {join.error && (
            <p role="alert" className="text-sm text-rose-300">
              {errorText(join.error, 'It could not join.')}
            </p>
          )}
        </div>
      </details>
    </li>
  )
}
