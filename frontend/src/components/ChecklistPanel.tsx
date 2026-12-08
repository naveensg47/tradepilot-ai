import type { Checklist, CheckStatus } from '../api/insightsTypes'
import { ScoreBadge } from './ScoreBadge'

/** Mark and colour of each item result. */
const MARKS: Readonly<Record<CheckStatus, { mark: string; className: string; word: string }>> = {
  PASS: { mark: '✓', className: 'text-emerald-300', word: 'passed' },
  PARTIAL: { mark: '½', className: 'text-amber-200', word: 'half passed' },
  FAIL: { mark: '✗', className: 'text-rose-300', word: 'failed' },
  NA: { mark: '–', className: 'text-slate-500', word: 'not counted' },
}

/**
 * The pre-trade checklist of a signal (ADR-0020): the score, then one plain line per check with ✓
 * or ✗. The weights sit in a folded note for those who want the arithmetic.
 */
export function ChecklistPanel({ checklist }: { checklist: Checklist }) {
  return (
    <section aria-label="Trade checklist" className="space-y-2">
      <div className="flex items-center gap-2">
        <h3 className="text-sm font-semibold text-slate-200">Trade checklist</h3>
        <ScoreBadge score={checklist.score} />
      </div>
      <ul className="grid gap-1 text-sm sm:grid-cols-2">
        {checklist.items.map((item) => {
          const m = MARKS[item.status]
          return (
            <li key={item.item} className="flex gap-2">
              <span aria-label={m.word} className={`w-4 font-bold ${m.className}`}>
                {m.mark}
              </span>
              <span className={item.status === 'NA' ? 'text-slate-500' : 'text-slate-300'}>
                {item.detail}
              </span>
            </li>
          )
        })}
      </ul>
      <details className="text-xs text-slate-500">
        <summary className="cursor-pointer">How the score works</summary>
        <p className="mt-1">
          Each check is worth points (
          {checklist.items.map((i) => `${i.label} ${i.weight}`).join(', ')}). The score is the
          points passed out of the points that could be checked; a check marked “–” is left out.
          Signals below your minimum score are not traded.
        </p>
      </details>
    </section>
  )
}
