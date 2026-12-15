/**
 * Setup grade of a trade (ADR-0064): A+ setups risk the full per-trade risk, weaker setups half.
 * The server sends A_PLUS or STANDARD; older trades have none.
 */
export type SetupGrade = 'A_PLUS' | 'STANDARD'

/** Plain words and colours for each grade. */
export const SETUP_GRADE_LABELS: Record<
  SetupGrade,
  { short: string; long: string; className: string }
> = {
  A_PLUS: {
    short: 'A+ · full size',
    long: 'A+ setup: strong AI conviction, strong score and the bigger trend agreeing, so full size.',
    className: 'border-amber-400/50 bg-amber-400/10 text-amber-200',
  },
  STANDARD: {
    short: 'Half size',
    long: 'Weaker setup: not every A+ check passed, so half the usual size.',
    className: 'border-slate-500/50 bg-slate-500/10 text-slate-300',
  },
}

/**
 * The label of a grade, or null when the trade has none (made before grades existed).
 *
 * @param grade the grade from the server
 */
export function setupGradeLabel(grade: string | null | undefined) {
  return grade === 'A_PLUS' || grade === 'STANDARD' ? SETUP_GRADE_LABELS[grade] : null
}
