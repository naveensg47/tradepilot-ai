import type {
  AiTest,
  AiTestOptions,
  VersionComparison,
  VersionResult,
  VetoResult,
} from '../api/aiTestTypes'

/** What a live read sees that a past one cannot (ADR-0137). */
export const NOT_RECORDED = [
  'News headlines and the event calendar',
  'The order book and the fear and greed index',
  "The AI's own earlier calls, lessons and waiting trades",
] as const

/** Dollars with cents. */
export function usd(value: number): string {
  return `$${value.toFixed(2)}`
}

/** Expected and highest cost of a test. */
export function testCost(
  options: AiTestOptions,
  moments: number,
  versions: number,
): { expected: number; most: number } {
  const expected = moments * versions * options.dollarsPerRead
  return { expected, most: expected * options.maxCostFactor }
}

/** What a sample of this size can show, said before money is spent. */
export function whatItCanShow(provablePct: number): string {
  return `Can show a real edge if the AI is right about ${Math.round(50 + provablePct)}% of the time or more.`
}

/** The main sentence about a version's forecasts. */
export function forecastVerdict(v: VersionResult): string {
  const f = v.forecasts
  const right = `Right ${Math.round(f.rightPct)}% of the time; guessing gives ${Math.round(f.chancePct)}%.`
  switch (f.verdict) {
    case 'TOO_FEW':
      return f.count === 0 ? 'No answers yet.' : `${right} Too few answers to judge.`
    case 'BETTER':
      return `${right} Better than guessing.`
    case 'WORSE':
      return `${right} Worse than guessing.`
    case 'NOT_PROVEN':
      return `${right} That can still be luck.`
  }
}

/** The main sentence about a version's trades. */
export function tradeVerdict(v: VersionResult): string {
  const t = v.trades
  if (t.trades === 0) {
    return 'No trades planned yet.'
  }
  const won = `${Math.round(t.wonPct)}% reached the first target; random entries ${Math.round(t.chanceWonPct)}%.`
  switch (t.verdict) {
    case 'TOO_FEW':
      return `${won} Too few trades to judge.`
    case 'BETTER':
      return `${won} Better than random entries after costs.`
    case 'WORSE':
      return `${won} Worse than random entries after costs.`
    case 'NOT_PROVEN':
      return `${won} That can still be luck.`
  }
}

/** The sentence comparing a version with the live instructions. */
export function comparisonVerdict(c: VersionComparison): string {
  const lead = Math.round(Math.abs(c.rightLeadPct))
  const than = 'than the current instructions'
  switch (c.verdict) {
    case 'TOO_FEW':
      return `${c.name}: too few shared answers to compare with the current instructions.`
    case 'BETTER':
      return `${c.name} was right ${lead} points more often ${than}. Run a second test before changing anything.`
    case 'WORSE':
      return `${c.name} was right ${lead} points less often ${than}.`
    case 'NOT_PROVEN':
      return lead === 0
        ? `${c.name} was right as often as the current instructions.`
        : `${c.name} was right ${lead} points ${c.rightLeadPct > 0 ? 'more' : 'less'} often ${than}, which can still be luck.`
  }
}

/** The sentence on whether the AI's veto picks the better trades. */
export function vetoVerdict(v: VetoResult): string {
  const both = `Trades it agreed with made ${signedRisk(v.agreedR)} on average, trades it turned down would have made ${signedRisk(v.rejectedR)}.`
  switch (v.verdict) {
    case 'TOO_FEW':
      return `${both} Too few to judge.`
    case 'BETTER':
      return `${both} It keeps the better trades.`
    case 'WORSE':
      return `${both} It turns down the better trades.`
    case 'NOT_PROVEN':
      return `${both} That difference can still be luck.`
  }
}

/** Where a test stands, in a few words. */
export function testStatus(t: AiTest): string {
  switch (t.status) {
    case 'PREPARING':
      return 'Getting ready'
    case 'RUNNING':
      return 'Running'
    case 'DONE':
      return 'Done'
    case 'STOPPED':
      return 'Stopped'
    case 'FAILED':
      return 'Failed'
  }
}

/** A result in multiples of the risk, with its sign. */
export function signedRisk(r: number): string {
  return `${r > 0 ? '+' : ''}${r.toFixed(2)}R`
}
