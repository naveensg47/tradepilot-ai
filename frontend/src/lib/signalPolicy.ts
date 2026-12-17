/**
 * Plain sentences for the signal policy in effect (U11). Pure, so tested. The share a standard
 * setup gets is the configured one, never an assumed half.
 */
import type { SignalPolicy } from '../api/signalsTypes'

/**
 * A gap in plain words, for example "15 minutes" or "1 hour".
 *
 * @param minutes the gap
 */
export function gapText(minutes: number): string {
  if (minutes % 60 === 0) {
    const hours = minutes / 60
    return hours === 1 ? '1 hour' : `${hours} hours`
  }
  return minutes === 1 ? '1 minute' : `${minutes} minutes`
}

/**
 * How often the AI reads each market, one line each.
 *
 * @param policy the policy
 * @param name display name of a market
 */
export function cadenceLines(policy: SignalPolicy, name: (symbol: string) => string): string[] {
  const ai = policy.aiReads
  if (!ai.enabled || ai.symbols.length === 0) {
    return ['The AI does not read the market on its own; it is only asked about code setups.']
  }
  const windows = ai.fastWindows.length > 0 ? ai.fastWindows.join(' and ') : 'the market opens'
  return ai.symbols.map((symbol) => {
    const own = ai.everyMinutesBySymbol[symbol]
    if (own != null) {
      return `${name(symbol)}: every ${gapText(own)} (not sped up in the opens).`
    }
    return `${name(symbol)}: every ${gapText(ai.everyMinutes)}, every ${gapText(ai.fastEveryMinutes)} in ${windows}.`
  })
}

/**
 * How setup quality sizes a trade, as short lines.
 *
 * @param policy the policy
 */
export function sizingLines(policy: SignalPolicy): string[] {
  const q = policy.setupQuality
  if (!q.enabled) {
    return ['Setup grading is off: every trade risks your full per-trade amount.']
  }
  const aPlus = [`conviction ${q.minConviction}/5 or more`, `checklist ${q.minScore}/100 or more`]
  if (q.needBigPicture) aPlus.push('the 1h and 4h trends on its side')
  return [
    `A+ setups (${aPlus.join(', ')}) risk your full per-trade amount.`,
    q.standardSharePct >= 100
      ? 'Standard setups also risk the full amount.'
      : `Standard setups risk ${q.standardSharePct}% of it.`,
  ]
}
