import { ReplayEvidence } from './ReplayEvidence'
import { useState } from 'react'
import { groups, parseStudy, periods, studyFindings, versions, type StudyRow } from '../lib/paired'

const reports = import.meta.glob<string>('../../../docs/validation/paired-replay/metrics.csv', {
  query: '?raw',
  import: 'default',
  eager: true,
})
function bundled() {
  const file = Object.values(reports)[0]
  try {
    return file ? parseStudy(file) : []
  } catch {
    return []
  }
}
const metrics = [
  ['Closed trades', 'closed'],
  ['Win rate', 'winRate'],
  ['Mean net R', 'mean'],
  ['Total R', 'total'],
  ['Profit factor', 'factor'],
  ['Max drawdown R', 'drawdown'],
  ['Mean win R', 'win'],
  ['Mean loss R', 'loss'],
  ['Mean cost R', 'cost'],
  ['Mean / SD', 'adjusted'],
  ['Entry fraction', 'conversion'],
  ['Censored', 'censored'],
] as const
function fmt(n: number | null | undefined, field: string) {
  if (n == null) return '—'
  if (field === 'closed' || field === 'censored') return String(n)
  if (field === 'winRate' || field === 'conversion') return (n * 100).toFixed(1) + '%'
  return n.toFixed(3)
}
const select = 'rounded border border-slate-700 bg-slate-950 px-3 py-2 text-sm text-slate-100'
export function StrategyComparison({
  instrument,
  onMarket,
}: { instrument?: string; onMarket?: (value: string) => void } = {}) {
  const [rows, setRows] = useState(bundled)
  const [source, setSource] = useState('Bundled replay')
  const [localMarket, setLocalMarket] = useState('BTCUSD')
  const market = instrument ?? localMarket
  const setMarket = onMarket ?? setLocalMarket
  const [period, setPeriod] = useState(periods[1])
  const [stress, setStress] = useState('1.0')
  const [dimension, setDimension] = useState('all')
  const [error, setError] = useState(false)
  const [loading, setLoading] = useState(false)
  const findings = studyFindings(rows, market)
  const filtered = rows.filter(
    (r) => r.market === market && r.start === period && r.stress === stress,
  )
  const pair = (dim: string, group: string) =>
    versions.map((v) =>
      filtered.find((r) => r.version === v && r.dimension === dim && r.group === group),
    )
  const [base, alt] = pair('all', 'all')
  const delta = base?.mean != null && alt?.mean != null ? alt.mean - base.mean : null
  const cohorts = [
    ...new Set(filtered.filter((r) => r.dimension === dimension).map((r) => r.group)),
  ]
  const scale = Math.max(
    0.01,
    ...filtered.filter((r) => r.dimension === dimension).map((r) => Math.abs(r.mean ?? 0)),
  )
  return (
    <section
      aria-label="Strategy comparison"
      className="overflow-hidden rounded-xl border border-slate-800 bg-slate-950 text-sm"
    >
      <header className="flex flex-wrap items-center justify-between gap-3 border-b border-slate-800 p-4">
        <div>
          <p className="text-xs font-semibold tracking-widest text-cyan-300 uppercase">
            Historical research · ADR-0092
          </p>
          <h2 className="mt-1 text-lg font-semibold">Current rule and new rule</h2>
        </div>
        <label className="text-xs text-slate-400">
          Open metrics.csv locally
          <input
            disabled={loading}
            type="file"
            accept=".csv"
            className="mt-1 block max-w-56 file:mr-2 file:rounded file:bg-slate-800 file:px-2 file:py-1 file:text-slate-200"
            onChange={async (e) => {
              const file = e.currentTarget.files?.[0]
              if (!file) return
              e.currentTarget.value = ''
              setLoading(true)
              setRows([])
              setError(false)
              try {
                if (file.size > 500000) throw new Error()
                setRows(parseStudy(await file.text()))
                setSource('Local file')
              } catch {
                setError(true)
              } finally {
                setLoading(false)
              }
            }}
          />
        </label>
      </header>
      {error ? (
        <p role="alert" className="p-5 text-amber-300">
          Could not verify the file. Select a complete ADR-0092 metrics.csv under 500 KB.
        </p>
      ) : !rows.length ? (
        <p className="p-5 text-slate-400">
          {loading
            ? 'Checking report…'
            : 'Open an ADR-0092 metrics.csv to compare both strategies. The file stays in this browser.'}
        </p>
      ) : (
        <>
          <div className="flex flex-wrap items-center gap-2 border-b border-slate-800 bg-slate-900/50 p-3">
            <select
              aria-label="Instrument"
              value={market}
              onChange={(e) => setMarket(e.target.value)}
              className={select}
            >
              <option value="BTCUSD">Bitcoin · 200 pts</option>
              <option value="XAUTUSD">Gold · 10 pts</option>
            </select>
            <select
              aria-label="Evaluation window"
              value={period}
              onChange={(e) => setPeriod(e.target.value)}
              className={select}
            >
              <option value={periods[1]}>Nov 2026 · never-seen check</option>
              <option value={periods[0]}>Oct 2026 · chosen on</option>
            </select>
            <select
              aria-label="Cost scenario"
              value={stress}
              onChange={(e) => setStress(e.target.value)}
              className={select}
            >
              <option value="1.0">Base costs</option>
              <option value="1.5">1.5× costs</option>
            </select>
            <span className="ml-auto text-xs text-slate-400">{source} · Offline only</span>
          </div>
          <div className="border-b border-slate-800 px-4 py-3 text-xs leading-5" role="status">
            <strong className={findings.length ? 'text-amber-300' : 'text-cyan-300'}>
              {findings.length ? 'New rule held back' : 'Good enough for a further test only'}
            </strong>
            <span className="ml-2 text-slate-400">Both windows and cost scenarios · {market}</span>
            {findings.length > 0 && <p>{findings.join(' · ')}</p>}
          </div>
          <div className="grid divide-slate-800 lg:grid-cols-2 lg:divide-x">
            <div className="p-4">
              <table className="w-full text-right tabular-nums">
                <thead className="text-xs text-slate-400">
                  <tr>
                    <th className="text-left">Metric</th>
                    <th>Current rule</th>
                    <th>New rule</th>
                  </tr>
                </thead>
                <tbody>
                  {metrics.map(([name, key]) => (
                    <tr
                      key={key}
                      className={
                        key === 'mean'
                          ? 'bg-cyan-950/50 font-semibold text-cyan-200'
                          : 'border-t border-slate-900'
                      }
                    >
                      <th className="py-2 text-left text-xs font-medium">{name}</th>
                      {[base, alt].map((r, i) => (
                        <td key={i} className="font-mono text-xs">
                          {fmt(r?.[key], key)}
                        </td>
                      ))}
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
            <div className="min-w-0 p-4">
              <div className="flex flex-wrap items-baseline justify-between gap-2">
                <h3 className="font-semibold">Net R per trade</h3>
                <select
                  aria-label="Break down by"
                  className={select}
                  value={dimension}
                  onChange={(e) => setDimension(e.target.value)}
                >
                  {groups.map((g, i) => (
                    <option key={g} value={g}>
                      {['Overall', 'Direction', 'Setup', 'Regime', 'UTC hours'][i]}
                    </option>
                  ))}
                </select>
              </div>
              <p className="my-3 text-xs text-slate-400">
                Overall difference{' '}
                <strong className="text-slate-100">{fmt(delta, 'mean')} R</strong> · new rule minus
                current rule
              </p>
              {cohorts.map((group) => (
                <div key={group} className="mb-4">
                  <p className="mb-1 text-xs uppercase text-slate-400">
                    {group.replaceAll('_', ' ')}
                  </p>
                  {pair(dimension, group).map((r, i) => (
                    <Bar key={i} row={r} scale={scale} alt={i === 1} />
                  ))}
                </div>
              ))}
              <p className="text-xs leading-5 text-slate-400">
                The current rule buys pullbacks in calm markets. The new rule waits until the market
                kind has stayed the same for three reads, then trades pullbacks in trends and
                stop-hunt reversals in sideways markets. A missing group shows a dash. A few trades
                prove nothing either way.
              </p>
              {source === 'Bundled replay' && <ReplayEvidence rows={[base, alt]} />}
              <p className="mt-3 border-t border-slate-800 pt-3 text-xs text-amber-200">
                Simulation only. Neither strategy can be activated from this comparison.
              </p>
            </div>
          </div>
        </>
      )}
    </section>
  )
}
function Bar({ row, scale, alt }: { row?: StudyRow; scale: number; alt: boolean }) {
  const n = row?.mean
  const width = n == null ? 0 : (Math.abs(n) / scale) * 50
  return (
    <div className="grid grid-cols-[6rem_1fr_4rem] items-center gap-2 py-1 text-xs">
      <div>
        {alt ? 'New rule' : 'Current rule'}
        <div className="text-slate-500">{row ? row.closed + ' closed' : '—'}</div>
      </div>
      <div className="relative h-5 bg-slate-900" aria-hidden>
        <span className="absolute left-1/2 h-full border-l border-slate-500" />
        <span
          className={'absolute top-1 h-3 ' + (alt ? 'bg-cyan-400' : 'bg-slate-400')}
          style={{ width: width + '%', left: (n != null && n < 0 ? 50 - width : 50) + '%' }}
        />
      </div>
      <span className="text-right font-mono">{fmt(n, 'mean')}</span>
    </div>
  )
}
