import { SelectionDrivers } from './SelectionDrivers'
import { useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import type { ForwardReport, Selection, ShadowReview } from '../api/forward'
import { fetchProposals, propose } from '../api/learningApi'
import type { ProposalDraft } from '../api/learningTypes'
import { ProposalRow } from './LearningIdeasSection'

const format = (n: number | null) => (n == null ? '—' : n.toFixed(2))
const stamp = (n: number) => new Date(n * 1000).toLocaleString()
const label = (s: string) => s.replaceAll('_', ' ').toLowerCase()
const direction = (d: number) => (d === 1 ? 'long' : d === -1 ? 'short' : 'flat')
const actions: Record<string, string> = {
  RESTORE_COVERAGE:
    'Collect complete windows. Check missing captures and unresolved outcomes before interpreting the ranking.',
  COLLECT: 'Keep observing until each period has enough paired observations and changed decisions.',
  RETAIN_CHAMPION:
    'Retain the sweep benchmark. Inspect losing changes and stressed results before testing another rule.',
  CHECK_DRIFT: 'Investigate the decline in recent mean points by regime before further evaluation.',
  COLLECT_PAPER: 'Collect more matching paper entries before requesting an independent study.',
  REQUEST_SEALED_STUDY:
    'Request a sealed study with new observations. Keep current trading rules unchanged.',
}

function Ranking({ pick: p }: { pick: Selection }) {
  return (
    <div className="space-y-1 border-l-2 border-cyan-800 pl-3">
      <p className="font-semibold text-cyan-200">
        {p.choice} · {direction(p.side)} · {p.regime}
      </p>
      <p>
        Entry {stamp(p.entry)} · target {format(p.target)} pts
      </p>
      {p.choice === 'WATCH' && (
        <p>
          Watch for a wick beyond {format(p.side === 1 ? p.low : p.high)} and a directional close
          back inside. Observation only.
        </p>
      )}
      {p.choice === 'RECHECK' && (
        <p>
          Review up to three later reads through {stamp(p.expires)}. Check the original wick at{' '}
          {format(p.side === 1 ? p.low : p.high)} and remaining target. Invalidation is scored at
          resolution.
        </p>
      )}
      {p.ranked.map((c, i) => (
        <div key={c.role} className="border-t border-slate-800 py-1">
          <b>
            {i + 1} · {c.role} {direction(c.side)}
          </b>{' '}
          · {label(c.reason)}
          <p>
            Stressed mean {format(c.stressedMean)} pts · {c.samples} prior · spare room{' '}
            {format(c.room)} pts
          </p>
        </div>
      ))}
    </div>
  )
}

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
        {existing || save.isSuccess ? 'Proposal recorded' : 'Save private proposal'}
      </button>
      <p>Accepting records your decision only. Settings, prompts and orders stay unchanged.</p>
      {history.isError && <p role="alert">Could not load private history.</p>}
      {save.isError && <p role="alert">Could not save this proposal.</p>}
      <ul>
        {items.map((p) => (
          <ProposalRow key={p.key} proposal={p} />
        ))}
      </ul>
    </div>
  )
}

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
      aria-label="Shadow selection"
      className="space-y-3 border-y border-slate-700 py-3 text-xs text-slate-300"
    >
      <div className="flex flex-wrap justify-between gap-2">
        <h3 className="font-semibold text-slate-100">Opportunity selection · v{s.version}</h3>
        <b className="text-amber-200">HOLD · shadow only</b>
      </div>
      <p>{action ?? 'Unknown study state. Keep collecting evidence.'}</p>
      <p>
        {s.pending} pending · {s.legacy} unranked · {s.missedSlots} missing comparison slots ·{' '}
        {s.gaps} unresolved or gapped
      </p>
      {capacity != null && capacity < minimum && (
        <p className="text-amber-200">
          At most {capacity} hourly pairs fit per period. The screen needs {minimum}.{' '}
          {r.days < 30
            ? 'Select a longer window.'
            : 'This window cannot satisfy the configured minimum.'}
        </p>
      )}
      {s.queue.length === 0 ? (
        <p>No planned window at this snapshot.</p>
      ) : (
        s.queue.map((x) => <Ranking key={x.entry} pick={x} />)
      )}
      <SelectionDrivers trials={s.trials} />
      <details>
        <summary className="cursor-pointer text-cyan-200">
          Champion and challenger · all regimes
        </summary>
        <p className="py-2">
          Sweep → ranked, in points. Each period needs {r.minPairs} pairs and {r.minChanges}{' '}
          changes. Hourly rows use every twelfth slot. A passing screen only supports independent
          study.
        </p>
        <div className="overflow-x-auto">
          <table className="w-full whitespace-nowrap text-right tabular-nums">
            <thead>
              <tr>
                <th className="text-left">Period</th>
                <th>Pairs / changes / fills</th>
                <th>Net</th>
                <th>Stressed</th>
                <th>Drawdown</th>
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
          My paper filter · {p.matched}/{p.eligible} retained
        </p>
        <p>
          Mean net R {format(p.baselineR)} → {format(p.filteredR)} · stressed filter{' '}
          {format(p.stressedFilteredR)}
        </p>
        <p>
          Closed paper signals activated in the entry slot only. Keep immediate same-direction
          selections. Other signals count as zero under the filter. No simulated fill for skipped
          entries.
        </p>
      </details>
      <details>
        <summary className="cursor-pointer text-cyan-200">
          Recent decisions · {s.recent.length}
        </summary>
        {s.recent.map((t) => (
          <details className="py-1" key={t.selection.entry}>
            <summary className="cursor-pointer">
              {stamp(t.selection.entry)} · {t.selection.choice} · {label(t.state)}
            </summary>
            <Ranking pick={t.selection} />
            <p>
              Sweep {format(t.baseline)} → ranked {format(t.net)} · stressed {format(t.stressed)}{' '}
              pts
            </p>
          </details>
        ))}
      </details>
      {action && (
        <details onToggle={(e) => setLearning(e.currentTarget.open)}>
          <summary className="cursor-pointer text-cyan-200">Private proposal and decisions</summary>
          {learning && <Learning key={draft.title} draft={draft} />}
        </details>
      )}
    </section>
  )
}
