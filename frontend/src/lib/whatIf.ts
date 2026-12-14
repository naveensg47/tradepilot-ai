import type { WhatIfScenario } from '../api/reportsTypes'

/** Section titles for the scenario groups, in the order they are shown. */
export const WHAT_IF_GROUPS: { group: string; title: string }[] = [
  { group: 'overall', title: 'Overall' },
  { group: 'conviction', title: 'By AI conviction' },
  { group: 'instrument', title: 'By instrument' },
  { group: 'side', title: 'Buys and sells' },
  { group: 'session', title: 'By time of day' },
  { group: 'exit', title: 'Other exits (estimate)' },
]

/**
 * An R value with its sign, for example "+1.25 R" or "−0.50 R".
 *
 * @param value R, or null
 */
export function formatR(value: number | null): string {
  if (value === null) return '–'
  const fixed = Math.abs(value).toFixed(2)
  if (value > 0) return `+${fixed} R`
  if (value < 0) return `−${fixed} R`
  return '0.00 R'
}

/** Text colour for an R value: green above zero, red below. */
export function rTone(value: number | null): string {
  if (value === null || value === 0) return 'text-slate-300'
  return value > 0 ? 'text-emerald-300' : 'text-rose-300'
}

/**
 * Scenarios of one group, with friendly instrument names.
 *
 * @param scenarios every scenario
 * @param group the group to keep
 * @param names symbol to display name
 */
export function scenariosOf(
  scenarios: WhatIfScenario[],
  group: string,
  names: Record<string, string>,
): WhatIfScenario[] {
  return scenarios
    .filter((s) => s.group === group && s.calls > 0)
    .map((s) => ({ ...s, label: rename(s.label, names) }))
}

/**
 * Replaces symbols in a text with their display names.
 *
 * @param text a label or finding
 * @param names symbol to display name
 */
export function rename(text: string, names: Record<string, string>): string {
  return Object.entries(names).reduce((out, [symbol, name]) => out.split(symbol).join(name), text)
}
