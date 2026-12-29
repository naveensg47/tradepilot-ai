export interface Slot {
  time: number
  state: string
  gate: string | null
  id: number | null
  decided: number | null
  ai: number | null
}
export interface Trial {
  watch: {
    decisionId: number
    source: number
    gate: string
    regime: string
    prior: number
    target: number
    atr: number
    friction: number
  }
  bars: { time: number; open: number; high: number; low: number; close: number }[]
  state: string
  side: number
  level: number
  trigger: number | null
  entry: number | null
  price: number | null
  stop: number | null
  net: number | null
  stressed: number | null
}
export interface Fill {
  id: number
  venue: string
  setup: string
  regime: string
  style: string
  side: string
  opened: number
  closed: number
  delay: number
  net: number
  fees: number
  reason: string | null
  favorable: number | null
  adverse: number | null
  entryDrift: number | null
  afterExit: number | null
  move: number | null
}
export interface Audit {
  symbol: string
  asOf: number
  nextClose: number
  slots: Slot[]
  trials: Trial[]
  fills: Fill[]
  eligible: number
  unavailable: number
  exposed: number
}
/** Exclude pending and unscheduled slots from missing checks. */
export function coverage(slots: Slot[]) {
  const due = slots.filter((x) => x.state !== 'PENDING' && x.state !== 'NOT_SCHEDULED')
  const good = due.filter((x) => x.state === 'RECORDED')
  const gaps: { start: number; end: number; state: string; count: number }[] = []
  for (const s of due) {
    if (s.state === 'RECORDED') continue
    const last = gaps.at(-1)
    if (last && last.state === s.state && last.end + 300 === s.time) {
      last.end = s.time
      last.count++
    } else gaps.push({ start: s.time, end: s.time, state: s.state, count: 1 })
  }
  return {
    gaps,
    good: good.length,
    due: due.length,
    last: good.at(-1),
    bar: slots
      .filter((x) => x.state === 'RECORDED' || x.state === 'NO_READ' || x.state === 'LATE')
      .at(-1),
    latest: due.at(-1),
  }
}
/** Average only known results. */
export function mean(values: (number | null)[]) {
  const valid = values.filter((v): v is number => v !== null && Number.isFinite(v))
  return valid.length ? valid.reduce((a, b) => a + b, 0) / valid.length : null
}
/** Measure each account and strategy from its own running peak. */
export function performance(fills: Fill[], detail: boolean) {
  const groups = new Map<string, Fill[]>()
  for (const f of [...fills].sort((a, b) => a.closed - b.closed || a.id - b.id)) {
    const key = [f.venue, f.setup, ...(detail ? [f.regime, f.style, f.side] : [])].join(' · ')
    const rows = groups.get(key) ?? []
    rows.push(f)
    groups.set(key, rows)
  }
  return [...groups]
    .map(([key, rows]) => {
      let peak = 0,
        dd = 0,
        net = 0,
        fees = 0,
        wins = 0
      for (const f of rows) {
        net += f.net
        fees += f.fees
        peak = Math.max(peak, net)
        dd = Math.max(dd, peak - net)
        if (f.net > 0) wins++
      }
      return {
        key,
        n: rows.length,
        net,
        fees,
        dd,
        wins,
        expectancy: net / rows.length,
        avgWin: mean(rows.filter((r) => r.net > 0).map((r) => r.net)),
        avgLoss: mean(rows.filter((r) => r.net < 0).map((r) => r.net)),
        delay: mean(rows.map((f) => f.delay)),
      }
    })
    .sort((a, b) => a.expectancy - b.expectancy)
}
/** Exclude unresolved paths from both comparison averages. */
export function comparison(trials: Trial[]) {
  const rows = trials.filter((t) => t.state === 'SCORED' && t.net !== null && t.stressed !== null)
  return {
    n: rows.length,
    net: mean(rows.map((t) => t.net)),
    stress: mean(rows.map((t) => t.stressed)),
    wins: rows.filter((t) => Number(t.net) > 0).length,
  }
}
