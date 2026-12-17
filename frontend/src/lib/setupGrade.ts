/**
 * Setup grade of a trade (ADR-0064): A+ setups risk the full per-trade risk, weaker setups the
 * configured share of it (half by default, but the trader can change it). The server sends A_PLUS
 * or STANDARD; trades made before grades, and trades made while grading was off, have none
 * (IR-08), so nothing shows a grade that was never given.
 *
 * The badge never guesses the size from the grade: it shows the risk the trade actually used.
 */
export type SetupGrade = 'A_PLUS' | 'STANDARD'

/** Plain words and colours for each grade. */
export const SETUP_GRADE_LABELS: Record<
  SetupGrade,
  { short: string; long: string; className: string }
> = {
  A_PLUS: {
    short: 'A+ setup',
    long: 'A+ setup: strong AI conviction, strong score and the bigger trend agreeing, so the full per-trade risk.',
    className: 'border-amber-400/50 bg-amber-400/10 text-amber-200',
  },
  STANDARD: {
    short: 'Weaker setup',
    long: 'Weaker setup: not every A+ check passed, so a smaller share of the per-trade risk (set in Signal settings).',
    className: 'border-slate-500/50 bg-slate-500/10 text-slate-300',
  },
}

/**
 * The label of a grade, or null when the trade has none (made before grades existed, or grading
 * was off). With the risk the trade used, the short text says it, for example "A+ setup · 3% risk".
 *
 * @param grade the grade from the server
 * @param riskPct the risk the trade or check actually used, percent of balance, when known
 */
export function setupGradeLabel(grade: string | null | undefined, riskPct?: string | null) {
  if (grade !== 'A_PLUS' && grade !== 'STANDARD') {
    return null
  }
  const label = SETUP_GRADE_LABELS[grade]
  const risk = riskPct != null && riskPct !== '' && Number(riskPct) > 0 ? riskPct : null
  return risk
    ? {
        ...label,
        short: `${label.short} · ${risk}% risk`,
        long: `${label.long} This trade used ${risk}% of the balance as risk.`,
      }
    : label
}
