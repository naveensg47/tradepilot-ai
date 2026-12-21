import { SelectionDrivers } from './SelectionDrivers'
import { useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import type { ForwardReport, Selection, ShadowReview } from '../api/forward'
import { fetchProposals, propose } from '../api/learningApi'
import type { ProposalDraft } from '../api/learningTypes'
import { ProposalRow } from './LearningIdeasSection'

/** A number with two decimals, or a dash when unknown. */
const format = (n: number | null) => (n == null ? '—' : n.toFixed(2))
/** Unix seconds as a local date and time. */
const stamp = (n: number) => new Date(n * 1000).toLocaleString()
/** A backend code in lower-case words. */
const label = (s: string) => s.replaceAll('_', ' ').toLowerCase()
/** A direction in plain words. */
const direction = (d: number) => (d === 1 ? 'buy' : d === -1 ? 'sell' : 'stay out')
/** What to do next, in plain words, for each state of the practice ranking. */
const actions: Record<string, string> = {
  RESTORE_COVERAGE:
    'Some moments or results are missing. Fill the gaps before reading anything into the ranking.',
  COLLECT: 'Keep watching: each period needs more side-by-side checks before we can judge.',
  RETAIN_CHAMPION:
    'Keep the current rule: the new ranking did not beat it. Look at where it lost before trying another idea.',
  CHECK_DRIFT:
    'Results got worse recently. Look at which kind of market it happened in before going further.',
  COLLECT_PAPER: 'Collect more matching paper trades before a fresh test.',
  REQUEST_SEALED_STUDY:
    'Promising. Next step is a fresh test on new data it has never seen. Trading rules stay as they are.',
}

/** Plain names of the practice ranking's picks. */
const CHOICE: Record<string, string> = {
  TAKE: 'Take',
  WATCH: 'Watch',
  RECHECK: 'Second look',
  PASS: 'Pass',
}

/** One practice pick: what, which way, when, and the ranked options behind it. */
function Ranking({ pick: p }: { pick: Selection }) {
  return (
    <div className="space-y-1 border-l-2 border-cyan-800 pl-3">
      <p className="font-semibold text-cyan-200">
        {CHOICE[p.choice] ?? p.choice} · {direction(p.side)} · {p.regime}
      </p>
      <p>
        Entry {stamp(p.entry)} · target {format(p.target)} pts
      </p>
      {p.choice === 'WATCH' && (
        <p>
          Watch for a wick past {format(p.side === 1 ? p.low : p.high)} and a candle closing back
          inside. Watching only.
        </p>
      )}
      {p.choice === 'RECHECK' && (
        <p>
          Look again at up to three later AI reads until {stamp(p.expires)}, with the wick at{' '}
          {format(p.side === 1 ? p.low : p.high)} and the target left. If the setup breaks, that
          counts at the end.
        </p>
      )}
      {p.ranked.map((c, i) => (
        <div key={c.role} className="border-t border-slate-800 py-1">
          <b>
            {i + 1} · {c.role} {direction(c.side)}
          </b>{' '}
          · {label(c.reason)}
          <p>
            Average with 50% higher costs {format(c.stressedMean)} pts · from {c.samples} earlier
            results · room left {format(c.room)} pts
          </p>
        </div>
      ))}
    </div>
  )
}

/** Saves the suggestion as a private idea for the trader to accept or reject; nothing is applied. */
function Learning({ draft }: { draft: ProposalDraft }) {
  const client = useQueryClient()
  const history = useQuery({ queryKey: ['learning-proposals'], queryFn: fetchProposals })
  const save = useMutation({
    mutationFn: propose,
    onSuccess: () => client.invalidateQueries({ queryKey: ['learning-proposals'] }),
  })
  const items =
    history.data?.filter(
      (p) => p.evidence.symbol === draft.symbol && p.title.startsWith('Shadow v'),
    ) ?? []
  const existing = items.some((p) => p.title === draft.title && p.status === 'PROPOSED')
  return (
    <div className="space-y-2">
      <p>{draft.reason}</p>
      <button
        type="button"
        disabled={!history.isSuccess || existing || save.isPending || save.isSuccess}
        onClick={() => save.mutate(draft)}
        className="rounded border border-cyan-700 px-3 py-2 text-cyan-200 disabled:opacity-50"
      >
        {existing || save.isSuccess ? 'Idea saved' : 'Save as a private idea'}
      </button>
      <p>Accepting only records your choice. Settings, AI instructions and orders do not change.</p>
      {history.isError && <p role="alert">Could not load your saved ideas.</p>}
      {save.isError && <p role="alert">Could not save this idea.</p>}
      <ul>
        {items.map((p) => (
          <ProposalRow key={p.key} proposal={p} />
        ))}
      </ul>
    </div>
  )
}

/**
 * Practice ranking (Shadow selection): a new way of choosing between setups, run on paper next to
 * the current rule and never placing orders. Plain-language pass (R18): "current rule vs new
 * ranking" instead of champion and challenger, "50% higher costs" instead of stressed.
 */
export function ShadowDesk({
  report: r,
  study: s,
}: {
  report: ForwardReport
  study: ShadowReview
}) {
  const [learning, setLearning] = useState(false)
  const capacity = r.rolling ? Math.ceil(r.rolling.expected / 12) : null
  const minimum = Math.max(r.minChanges, r.minPairs)
  const action = actions[s.recommendation]
  const p = s.paper
  const at = new Date(r.asOf * 1000)
  const draft: ProposalDraft = {
    title:
      'Shadow v' + s.version + ' · ' + r.symbol + ' · ' + r.days + 'd · ' + label(s.recommendation),
    change: action,
    reason: [
      at.toISOString(),
      s.missedSlots + ' missing slots, ' + s.gaps + ' gaps',
      ...s.trials.map(
        (t) =>
          t.period +
          ' ' +
          t.pairs +
          ' pairs, ' +
          t.changes +
          ' changes, sweep ' +
          format(t.champion) +
          ' vs ranked ' +
          format(t.challenger) +
          ' pts, stressed ' +
          format(t.stressedChampion) +
          ' vs ' +
          format(t.stressedChallenger),
      ),
      p.matched +
        '/' +
        p.eligible +
        ' paper retained, mean R ' +
        format(p.baselineR) +
        ' vs ' +
        format(p.filteredR),
    ].join(' · '),
    symbol: r.symbol,
    day: at.toLocaleDateString('sv-SE', { timeZone: 'Asia/Kolkata' }),
    asOf: at.toISOString(),
    planIds: [],
  }
  return (
    <section
      aria-label="Practice ranking"
      className="space-y-3 border-y border-slate-700 py-3 text-xs text-slate-300"
    >
      <div className="flex flex-wrap justify-between gap-2">
        <h3 className="font-semibold text-slate-100">Practice ranking · version {s.version}</h3>
        <b className="text-amber-200">Practice only · places no orders</b>
      </div>
      <p>{action ?? 'State not known. Keep watching.'}</p>
      <p>
        {s.pending} still running · {s.legacy} older, not ranked · {s.missedSlots} moments missing ·{' '}
        {s.gaps} without a result
      </p>
      {capacity != null && capacity < minimum && (
        <p className="text-amber-200">
          Only {capacity} hourly checks fit in each period, but {minimum} are needed.{' '}
          {r.days < 30 ? 'Pick a longer period.' : 'Even this period is too short.'}
        </p>
      )}
      {s.queue.length === 0 ? (
        <p>No pick planned right now.</p>
      ) : (
        s.queue.map((x) => <Ranking key={x.entry} pick={x} />)
      )}
      <SelectionDrivers trials={s.trials} />
      <details>
        <summary className="cursor-pointer text-cyan-200">
          Current rule vs new ranking · all market kinds
        </summary>
        <p className="py-2">
          Current rule → new ranking, in points. Each period needs {r.minPairs} side-by-side checks
          and {r.minChanges} times the ranking chose differently. One check per hour. Even a pass
          only earns a fresh test, not a switch.
        </p>
        <div className="overflow-x-auto">
          <table className="w-full whitespace-nowrap text-right tabular-nums">
            <thead>
              <tr>
                <th className="text-left">Period</th>
                <th>Checks / changed / trades</th>
                <th>After costs</th>
                <th>Costs +50%</th>
                <th>Worst dip</th>
              </tr>
            </thead>
            <tbody>
              {s.trials.map((t) => (
                <tr className="border-t border-slate-800" key={t.period}>
                  <th className="py-2 text-left" scope="row">
                    {t.period}
                    <br />
                    {label(t.status)}
                  </th>
                  <td className="pl-3">
                    {t.pairs} / {t.changes} / {t.fills}
                  </td>
                  {[
                    [t.champion, t.challenger],
                    [t.stressedChampion, t.stressedChallenger],
                    [t.baseDrawdown, t.drawdown],
                  ].map(([a, b], i) => (
                    <td className="pl-3" key={i}>
                      {t.pairs ? format(a) + ' → ' + format(b) : '—'}
                    </td>
                  ))}
                </tr>
              ))}
            </tbody>
          </table>
        </div>
        <p className="pt-2 font-semibold">
          Your paper trades with the new ranking · {p.matched} of {p.eligible} kept
        </p>
        <p>
          Average R {format(p.baselineR)} → {format(p.filteredR)} · with 50% higher costs{' '}
          {format(p.stressedFilteredR)}
        </p>
        <p>
          Only closed paper trades that started at the planned time. Trades the new ranking would
          also have taken, the same way, are kept; the others count as zero. A skipped trade is
          never given a made-up fill.
        </p>
      </details>
      <details>
        <summary className="cursor-pointer text-cyan-200">Recent picks · {s.recent.length}</summary>
        {s.recent.map((t) => (
          <details className="py-1" key={t.selection.entry}>
            <summary className="cursor-pointer">
              {stamp(t.selection.entry)} · {CHOICE[t.selection.choice] ?? t.selection.choice} ·{' '}
              {label(t.state)}
            </summary>
            <Ranking pick={t.selection} />
            <p>
              Current rule {format(t.baseline)} → new ranking {format(t.net)} · with 50% higher
              costs {format(t.stressed)} pts
            </p>
          </details>
        ))}
      </details>
      {action && (
        <details onToggle={(e) => setLearning(e.currentTarget.open)}>
          <summary className="cursor-pointer text-cyan-200">Save as an idea for later</summary>
          {learning && <Learning key={draft.title} draft={draft} />}
        </details>
      )}
    </section>
  )
}
