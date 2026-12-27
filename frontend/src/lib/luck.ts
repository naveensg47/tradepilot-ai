import type { RobustnessReport, Verdict } from '../api/researchTypes'

/** A strategy or playbook with its checks. */
interface Checked {
  verdict: Verdict
  robustness?: RobustnessReport | null
}

/**
 * What the comparison with luck says about one result (ADR-0150): it beat luck, it could be luck,
 * or null when its search was made before the comparison existed.
 *
 * @param item strategy or playbook
 */
export function beatsLuck(item: Checked): boolean | null {
  return item.robustness?.checks.find((c) => c.code === 'BEATS_LUCK')?.passed ?? null
}

/** What to say above the strategies found for one market and trade type. */
export type LuckMessage = 'NONE_BEATS_LUCK' | 'SEARCH_AGAIN'

/**
 * Whether the trader must be told that nothing found is proven, or that an older search has to be
 * repeated because its "passed" still ignored luck. Null when there is nothing to add.
 *
 * @param items everything found for the slot
 */
export function luckMessage(items: readonly Checked[]): LuckMessage | null {
  const answers = items.map(beatsLuck)
  if (answers.includes(true)) {
    return null
  }
  if (answers.includes(false)) {
    return 'NONE_BEATS_LUCK'
  }
  return items.some((i) => i.verdict === 'HELD_UP') ? 'SEARCH_AGAIN' : null
}
