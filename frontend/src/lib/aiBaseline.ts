import type { BaselineScore } from '../api/reportsTypes'

/** A result in R with its sign, for example "+3.5R" or "−1R"; a dash with nothing scored. */
export function signedR(score: BaselineScore): string {
  if (score.scored === 0) return '–'
  const v = score.totalR
  const abs = Math.abs(v)
    .toFixed(2)
    .replace(/\.?0+$/, '')
  if (v === 0) return '0R'
  return `${v > 0 ? '+' : '−'}${abs}R`
}

/** "4 won, 2 lost of 6 scored (1 still open)". */
export function scoreLine(score: BaselineScore): string {
  const base = `${score.wins} won, ${score.losses} lost of ${score.scored} scored`
  return score.unscored > 0 ? `${base} (${score.unscored} not finished)` : base
}

/** Milliseconds as seconds with one decimal, for example "2.4 s". */
export function seconds(ms: number): string {
  return `${(ms / 1000).toFixed(1)} s`
}
