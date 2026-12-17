import { setupGradeLabel } from '../lib/setupGrade'

/**
 * "A+ setup · 3% risk" or "Weaker setup · 1.5% risk" pill for a trade or a taken check (ADR-0064).
 * The risk is the one the trade actually used, never a size guessed from the grade (IR-08). Hover
 * (or long press) explains it in a sentence. Renders nothing for trades made before setup grades
 * or while grading was off.
 */
export function SetupGradeBadge({
  grade,
  riskPct,
}: {
  grade: string | null | undefined
  riskPct?: string | null
}) {
  const label = setupGradeLabel(grade, riskPct)
  if (!label) {
    return null
  }
  return (
    <span
      title={label.long}
      className={`rounded-full border px-2 py-0.5 text-xs font-medium ${label.className}`}
    >
      {label.short}
    </span>
  )
}
