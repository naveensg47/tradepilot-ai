import { useQuery } from '@tanstack/react-query'
import { fetchLevelCalls } from '../api/insightsApi'
import type { LevelCall } from '../api/insightsTypes'
import { currentCalls, expectLine, recordLine, resultLabel } from '../lib/levelCalls'
import { formatAge, formatPriceToTick } from '../lib/format'

/** New calls come with the AI's reads, minutes apart. */
const POLL_MS = 30_000

/** Props of {@link LevelCallsCard}. */
interface LevelCallsCardProps {
  symbol: string
  tickSize?: string
}

/**
 * "What the AI expects at the next levels" (ADR-0122): for the nearest resistance and support,
 * whether price should turn back, break through or fake a breakout, how many points it should then
 * go and why; with how the AI's finished calls turned out.
 */
export function LevelCallsCard({ symbol, tickSize }: LevelCallsCardProps) {
  const query = useQuery({
    queryKey: ['insights', 'level-calls', symbol],
    queryFn: () => fetchLevelCalls(symbol),
    refetchInterval: POLL_MS,
  })
  const calls = query.data
  const current = calls ? currentCalls(calls) : []
  return (
    <section
      aria-label="What the AI expects at the next levels"
      className="rounded-xl border border-slate-800 bg-slate-900/60 p-4"
    >
      <h2 className="text-sm font-semibold text-slate-200">
        What the AI expects at the next levels
      </h2>
      {query.isPending && <p className="mt-2 text-sm text-slate-400">Loading…</p>}
      {query.error && (
        <p role="alert" className="mt-2 text-sm text-rose-300">
          Could not load the level calls.
        </p>
      )}
      {calls && (
        <>
          <p className="mt-1 text-xs text-slate-400">{recordLine(calls)}</p>
          {current.length === 0 && (
            <p className="mt-3 text-sm text-slate-400">
              No open call. The AI gives one for the nearest level on each side when it next reads
              this market.
            </p>
          )}
          <ul className="mt-3 grid gap-3 md:grid-cols-2">
            {current.map((c) => (
              <li
                key={`${c.decisionId}:${c.side}`}
                className={`rounded-lg border-l-4 bg-slate-950/50 p-3 text-sm ${
                  Number(c.target) > Number(c.level) ? 'border-emerald-500' : 'border-rose-500'
                }`}
              >
                <p className="text-xs text-slate-400">
                  {c.side === 'RESISTANCE' ? 'Resistance' : 'Support'}{' '}
                  <span className="font-mono text-slate-200 tabular-nums">
                    {formatPriceToTick(c.level, tickSize)}
                  </span>{' '}
                  · {resultLabel(c)}
                </p>
                <p className="mt-1 font-semibold text-slate-100">{expectLine(c)}</p>
                <p className="mt-1 text-slate-300">{c.reason}</p>
                <p className="mt-2 text-xs text-slate-400">
                  Aims for {formatPriceToTick(c.target, tickSize)} · said {formatAge(c.madeAt)}
                </p>
              </li>
            ))}
          </ul>
          {calls.past.length > 0 && (
            <details className="mt-3 text-sm">
              <summary className="cursor-pointer text-sky-300">Finished calls</summary>
              <ul className="mt-2 divide-y divide-slate-800">
                {calls.past.map((c) => (
                  <PastCall key={`${c.decisionId}:${c.side}`} call={c} tickSize={tickSize} />
                ))}
              </ul>
            </details>
          )}
        </>
      )}
    </section>
  )
}

/** One finished call on a line: the level, what the AI expected, and whether it was right. */
function PastCall({ call, tickSize }: { call: LevelCall; tickSize?: string }) {
  return (
    <li className="flex flex-wrap items-baseline justify-between gap-2 py-2">
      <span className="text-slate-300">
        <span className="font-mono tabular-nums">{formatPriceToTick(call.level, tickSize)}</span> ·{' '}
        {expectLine(call)}
      </span>
      <span
        className={`font-medium ${call.result === 'RIGHT' ? 'text-emerald-300' : 'text-rose-300'}`}
      >
        {resultLabel(call)}
      </span>
    </li>
  )
}
