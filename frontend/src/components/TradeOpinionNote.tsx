import { useQuery } from '@tanstack/react-query'
import type { StrategyBasis } from '../api/strategyTypes'
import { fetchTradeOpinion, type TradeOpinion } from '../api/tradeOpinionApi'
import { formatWhen } from '../lib/format'

/** The verdict in plain words with its colour. */
const VERDICTS: Record<NonNullable<TradeOpinion['verdict']>, [string, string]> = {
  AGREES: ['Likes this trade', 'text-emerald-300'],
  UNSURE: ['Not sure about this trade', 'text-amber-300'],
  DISAGREES: ['Would not take this trade', 'text-rose-300'],
}

/** An opinion that is still to come is asked for again this often. */
const WAITING_POLL_MS = 15_000

/**
 * What the AI thinks of a trade that a fixed rule took without asking it (ADR-0175). It is only for
 * reading: the rule decides. Renders nothing for the AI's own trades and for trades without one.
 */
export function TradeOpinionNote({
  decisionId,
  strategy,
  brief = false,
  className = '',
}: {
  decisionId: number
  strategy: StrategyBasis | null | undefined
  /** Only the verdict, for lists. */
  brief?: boolean
  className?: string
}) {
  const byRule = strategy?.origin === 'ADOPTED' || strategy?.origin === 'FIXED_RULE'
  const { data } = useQuery({
    queryKey: ['autopilot', 'trade-opinion', decisionId],
    queryFn: () => fetchTradeOpinion(decisionId),
    enabled: byRule,
    refetchInterval: (q) => (q.state.data?.waiting ? WAITING_POLL_MS : false),
  })
  if (!byRule || !data) {
    return null
  }
  if (!data.verdict) {
    // Once no answer will come any more, only a failed try is worth a line.
    if (!data.waiting && !data.unavailable) return null
    return (
      <p className={`text-sm text-slate-400 ${className}`}>
        AI opinion:{' '}
        {data.unavailable
          ? `the AI could not answer${data.waiting ? ' yet and will be asked again' : ''}. ${data.unavailable}`
          : 'being written…'}
      </p>
    )
  }
  const [words, tone] = VERDICTS[data.verdict]
  const parts = [
    ['For it', data.inFavour],
    ['Against it', data.against],
    ['Watch', data.watch],
  ]
  return (
    <section aria-label="AI opinion" className={`space-y-1 text-sm ${className}`}>
      <p className="text-slate-400">
        AI opinion: <span className={`font-medium ${tone}`}>{words}</span>
      </p>
      {!brief && (
        <>
          {/* Not a <dl>: the running trade's card styles those as price tiles. */}
          <ul className="space-y-1">
            {parts.map(([label, text]) => (
              <li key={label} className="sm:flex sm:gap-3">
                <span className="mr-2 shrink-0 text-xs font-medium text-slate-400 sm:mr-0 sm:w-20 sm:pt-0.5">
                  {label}
                </span>
                <span className="text-slate-200">{text}</span>
              </li>
            ))}
          </ul>
          <p className="text-xs text-slate-500">
            {data.givenAt && `Given ${formatWhen(Date.parse(data.givenAt))}, after the entry. `}
            Only for reading: the fixed rule decides the trade.
          </p>
        </>
      )}
    </section>
  )
}
