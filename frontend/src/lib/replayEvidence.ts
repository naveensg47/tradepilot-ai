import type { StudyRow } from './paired'

const files = import.meta.glob<string>(
  [
    '../../../docs/validation/paired-replay/costs.csv',
    '../../../docs/validation/entry-delay/results.csv',
  ],
  { query: '?raw', import: 'default', eager: true },
)
const costsHeader =
  'market,start,stress,version,closed,gross_positive,erased,mean_gross_R,fees_with_tax_R,spread_R,fixed_slip_R,stop_extra_R,funding_R,mean_net_R'
const delayHeader =
  'market,start,stress,version,resolved,unavailable,censored,matched,better,worse,tied,original_mean_R,delayed_mean_R,delta_R'

function lookup(row: StudyRow, file: string | undefined, header: string) {
  if (!file) return
  const [first, ...lines] = file.trim().split(/\r?\n/)
  if (first !== header) return
  const prefix = [row.market, row.start, row.stress, row.version, ''].join(',')
  const matches = lines.filter((line) => line.startsWith(prefix))
  if (matches.length !== 1) return
  const cells = matches[0].slice(prefix.length).split(',')
  if (
    cells.length !== 10 ||
    cells.some((v) => !/^-?\d+(\.\d+)?([eE][+-]?\d+)?$/.test(v) || !Number.isFinite(Number(v)))
  )
    return
  return cells.map(Number)
}

export function evidence(row: StudyRow, reports = files) {
  const cost = lookup(row, reports['../../../docs/validation/paired-replay/costs.csv'], costsHeader)
  const delay = lookup(
    row,
    reports['../../../docs/validation/entry-delay/results.csv'],
    delayHeader,
  )
  if (!cost || !delay || row.mean == null || row.cost == null || row.dimension !== 'all') return
  const [closed, positive, erased, gross, fees, spread, fixed, extra, funding, net] = cost
  const [resolved, missing, censored, matched, better, worse, ties, now, later, delta] = delay
  const total = fees + spread + fixed + extra + funding
  if (
    [...cost.slice(0, 3), ...delay.slice(0, 7)].some((v) => !Number.isSafeInteger(v) || v < 0) ||
    closed !== row.closed ||
    resolved !== closed ||
    positive > closed ||
    erased > positive ||
    matched === 0 ||
    matched + missing + censored !== closed ||
    better + worse + ties !== matched ||
    Math.abs(net - row.mean) > 1e-5 ||
    Math.abs(total - row.cost) > 1e-5 ||
    Math.abs(gross - total - net) > 1e-6 ||
    Math.abs(later - now - delta) > 1e-6 ||
    (matched === closed && Math.abs(now - net) > 1e-6)
  )
    return
  return {
    gross,
    net,
    fees,
    spread,
    slip: fixed + extra,
    funding,
    positive,
    erased,
    matched,
    better,
    worse,
    ties,
    now,
    later,
    delta,
    excluded: missing + censored,
  }
}
