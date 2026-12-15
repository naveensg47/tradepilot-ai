import type { RobustnessReport } from '../api/researchTypes'
import { CHECK_LABELS, costSentence } from '../lib/research'

/**
 * The checks behind a strategy's verdict (ADR-0067), one plain line each with a tick or a cross,
 * then what costs ate and the worst dip to be ready for. Shown inside "Details for learning".
 */
export function RobustnessChecks({ report }: { report: RobustnessReport }) {
  return (
    <div className="space-y-1">
      <p className="text-xs font-medium text-slate-300">Checks before trusting it</p>
      <ul className="space-y-0.5 text-xs">
        {report.checks.map((c) => (
          <li key={c.code} className="flex gap-2">
            <span
              aria-label={c.passed ? 'passed' : 'not passed'}
              className={c.passed ? 'text-emerald-300' : 'text-rose-300'}
            >
              {c.passed ? '✓' : '✗'}
            </span>
            <span className="text-slate-300">
              <span className="font-medium">{CHECK_LABELS[c.code] ?? c.code}.</span>{' '}
              <span className="text-slate-400">{c.detail}.</span>
            </span>
          </li>
        ))}
      </ul>
      <p className="text-xs text-slate-400">{costSentence(report)}</p>
    </div>
  )
}
