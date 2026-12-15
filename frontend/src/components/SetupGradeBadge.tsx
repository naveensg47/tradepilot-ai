import { setupGradeLabel } from '../lib/setupGrade'

/**
 * "A+ · full size" or "Half size" pill for a trade or a taken check (ADR-0064). Hover (or long
 * press) explains it in a sentence. Renders nothing for trades made before setup grades.
 */
export function SetupGradeBadge({ grade }: { grade: string | null | undefined }) {
  const label = setupGradeLabel(grade)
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
