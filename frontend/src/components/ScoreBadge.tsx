/**
 * The signal's checklist score as a small badge (ADR-0020): green from 75, amber from 60 (the
 * default minimum), red below. Shows nothing for decisions without a score.
 */
export function ScoreBadge({ score }: { score: number | null | undefined }) {
  if (score == null) {
    return null
  }
  const colour =
    score >= 75
      ? 'bg-emerald-500/15 text-emerald-300'
      : score >= 60
        ? 'bg-amber-500/15 text-amber-200'
        : 'bg-rose-500/15 text-rose-300'
  return (
    <span
      className={`rounded-full px-2 py-0.5 text-xs font-semibold ${colour}`}
      title="Checklist score: how many of the trade checks passed, out of 100"
    >
      Score {score}
    </span>
  )
}
