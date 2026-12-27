import { useMutation, useQueryClient } from '@tanstack/react-query'
import { errorText } from '../api/http'
import { adoptPlaybook, adoptStrategy } from '../api/researchApi'
import type { CandidateResult, SearchWindow } from '../api/researchTypes'
import { afterPickingFact } from '../lib/afterPicking'
import { assetName } from '../lib/decisions'
import { formatNumber } from '../lib/format'
import {
  adoptionFacts,
  candleWord,
  checksSummary,
  entryRule,
  exitRule,
  FAMILY_LABELS,
  STYLE_LABELS,
  VERDICT_CLASS,
  VERDICT_LABELS,
} from '../lib/research'
import { ADOPTED_KEY, LIVE_KEY } from '../lib/strategyKeys'
import type { FoundStrategy } from '../lib/strategySlots'
import { AdoptReview } from './AdoptReview'
import { StrategyDetails } from './StrategyDetails'

/** Props of {@link StrategyRow}. */
interface StrategyRowProps {
  found: FoundStrategy
  searchId: number
  candidates: CandidateResult[]
  window: SearchWindow | undefined
  /** What a strategy trade risks now, percent of the balance; null while unknown. */
  riskPct: number | null
}

/**
 * One found strategy as a single line: name, kind and result on the months it never saw. Opening it
 * shows its rules in words, the review before using it, and all the numbers.
 */
export function StrategyRow({ found, searchId, candidates, window, riskPct }: StrategyRowProps) {
  const queryClient = useQueryClient()
  const { item, single, playbook } = found
  const adopt = useMutation({
    mutationFn: async () => {
      await (single ? adoptStrategy(searchId, item.id) : adoptPlaybook(searchId, item.id))
    },
    onSuccess: () =>
      Promise.all([
        queryClient.invalidateQueries({ queryKey: ADOPTED_KEY }),
        queryClient.invalidateQueries({ queryKey: LIVE_KEY }),
      ]),
  })
  const { unseen } = item
  const afterPicking = afterPickingFact(item)
  const checks = checksSummary(item.robustness)
  return (
    <li aria-label={found.name}>
      <details className="strategy-row">
        <summary>
          <span className="min-w-0 grow">
            <span className="flex flex-wrap items-center gap-x-2 gap-y-1">
              <span className="font-medium text-slate-100">{found.name}</span>
              {/* The other groups say their verdict once, in their heading. */}
              {item.verdict === 'HELD_UP' && (
                <span
                  className={`rounded-full px-2 py-0.5 text-xs ring-1 ${VERDICT_CLASS.HELD_UP}`}
                >
                  {VERDICT_LABELS.HELD_UP}
                </span>
              )}
            </span>
            <span className="mt-0.5 block text-xs text-slate-400">
              {found.kind} · {candleWord(item.timeframe)} candles
            </span>
          </span>
          <span className="shrink-0 text-right">
            <span
              className={`block font-semibold tabular-nums ${
                unseen.totalR > 0 ? 'text-emerald-300' : 'text-rose-300'
              }`}
            >
              {unseen.totalR > 0 ? '+' : ''}
              {formatNumber(unseen.totalR, 1)}R
            </span>
            <span className="block text-xs text-slate-400">
              {unseen.trades} trades, {formatNumber(unseen.winRatePct, 0)}% won
            </span>
          </span>
        </summary>
        <div className="space-y-3 border-t border-slate-800 p-4 text-sm">
          {single && (
            <>
              <p className="text-slate-200">{entryRule(single)}</p>
              <p className="text-slate-400">{exitRule(single)}</p>
            </>
          )}
          {playbook && (
            <dl className="space-y-2">
              <PlaybookPart label="Trending market" part={playbook.trending} />
              <PlaybookPart label="Sideways market" part={playbook.ranging} />
            </dl>
          )}
          {checks && <p className="text-xs text-slate-400">{checks}</p>}
          <AdoptReview
            label="Adopt"
            blockedReason={
              item.verdict === 'FAILED'
                ? 'It lost money on the months it never saw, so it cannot be used.'
                : null
            }
            inUse={false}
            facts={[...adoptionFacts(item, window), ...(afterPicking ? [afterPicking] : [])]}
            target={`${found.name} for ${STYLE_LABELS[item.style].toLowerCase()} trades on ${assetName(item.symbol)}`}
            pending={adopt.isPending}
            error={adopt.error ? errorText(adopt.error, 'Could not adopt it.') : null}
            onConfirm={() => adopt.mutate()}
          />
          <StrategyDetails
            found={found}
            candidates={candidates}
            window={window}
            riskPct={riskPct}
          />
        </div>
      </details>
    </li>
  )
}

/** What a playbook does in one kind of market: its strategy in words, or nothing. */
function PlaybookPart({ label, part }: { label: string; part: CandidateResult | null }) {
  return (
    <div>
      <dt className="text-xs text-slate-400">{label}</dt>
      <dd className="text-slate-300">
        {part ? (
          <>
            <span className="font-medium text-slate-100">{FAMILY_LABELS[part.family]}</span>
            {part.withTrendOnly ? ' (only with the trend)' : ''}. {entryRule(part)}{' '}
            <span className="text-slate-400">{exitRule(part)}</span>
          </>
        ) : (
          'Does not trade: nothing worked well enough here.'
        )}
      </dd>
    </div>
  )
}
