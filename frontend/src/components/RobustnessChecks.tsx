import type { RobustnessReport } from '../api/researchTypes'
import { CHECK_LABELS, costSentence } from '../lib/research'
import { CheckList } from './CheckList'

/**
 * The checks behind a strategy's verdict (ADR-0067), one plain line each with a tick or a cross,
 * then what costs ate and the worst dip to be ready for. Shown inside "Details for learning".
 */
export function RobustnessChecks({ report }: { report: RobustnessReport }) {
  return (
    <div className="space-y-1">
      <p className="text-xs font-medium text-slate-300">Checks before trusting it</p>
      <CheckList checks={report.checks} labels={CHECK_LABELS} />
      <p className="text-xs text-slate-400">{costSentence(report)}</p>
    </div>
  )
}
