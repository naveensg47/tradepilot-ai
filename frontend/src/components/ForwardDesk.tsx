import { ShadowDesk } from './ShadowDesk'
import type { Audit, AiStudy } from '../api/forward'
import { useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { Link } from 'react-router'
import { fetchForward, type ForwardReport, type Forecast } from '../api/forward'

const fmt = (v: number | null) => (v == null ? '—' : v.toFixed(2))
const side = (v: number | null) =>
  v == null ? 'Absent' : v === 0 ? 'Flat' : v === 1 ? 'Long' : 'Short'
const stamp = (v: number) => new Date(v * 1000).toLocaleString()
const selectClass = 'w-full rounded border border-slate-700 bg-slate-950 p-2 text-slate-200'

export function ForecastLine({ f }: { f: Forecast }) {
  const direction = f.sweep || f.breakout || f.watch
  const room = direction > 0 ? f.up : direction < 0 ? f.down : null
  const needed = f.target + f.friction
  return (
    <div className="space-y-1 text-xs text-slate-300">
      <div className="flex flex-wrap justify-between gap-1 text-cyan-200">
        <b>
          {f.sweep ? 'Sweep' : f.breakout ? 'Breakout' : f.watch ? 'Watch' : 'No setup'} ·{' '}
          {side(direction)}
        </b>
        <span>AI · {side(f.ai)}</span>
      </div>
      <p>
        {f.session} · {f.regime}{' '}
        {f.breakout !== 0 && (f.fragile ? ' · Fragile breakout' : ' · Firm breakout')}
      </p>
      <p>
        Directional median {fmt(room)} / {fmt(needed)} pts needed ·{' '}
        {room == null ? 'Unrated' : room >= needed ? 'Qualified' : 'Below threshold'}
      </p>
      <p className="text-slate-400">
        Research target {fmt(f.target)} + costs {fmt(f.friction)} · 24h history
      </p>
    </div>
  )
}

export function ForwardDesk({ symbol, compact = false }: { symbol: string; compact?: boolean }) {
  const [days, setDays] = useState(7)
  const { data, error } = useQuery({
    queryKey: ['reports', 'forward', symbol, days],
    queryFn: () => fetchForward(symbol, days),
    refetchInterval: 60000,
    retry: false,
  })
  const latest = data?.recent?.[0]
  return (
    <section className="space-y-3 border-y border-slate-800 py-3 text-xs leading-relaxed text-slate-300 tabular-nums">
      <header className="flex items-center justify-between">
        <strong className="text-sm text-slate-100">
          {compact ? 'Last shadow forecast' : 'Forward evidence'}
        </strong>
        {!compact && (
          <select
            aria-label="Rolling window"
            className="bg-slate-900 p-1"
            value={days}
            onChange={(e) => setDays(Number(e.target.value))}
          >
            {[7, 14, 30].map((n) => (
              <option key={n} value={n}>
                {n} days
              </option>
            ))}
          </select>
        )}
      </header>
      {error || (data && (data.symbol !== symbol || data.days !== days || !data.recent)) ? (
        <p>Forward report unavailable.</p>
      ) : !data ? (
        <p>Loading observations…</p>
      ) : compact ? (
        latest ? (
          <>
            <HealthStrip report={data} compact />
            <p>
              {latest.forecast.entry < data.asOf ? 'Past entry' : 'Entry window'} ·{' '}
              {stamp(latest.forecast.entry)}
            </p>
            <ForecastLine f={latest.forecast} />
            {data.shadow?.queue
              .filter((p) => p.choice !== 'PASS')
              .map((p) => (
                <p key={p.entry} className="text-xs text-cyan-200">
                  Shadow · {p.choice} · {side(p.side)} ·{' '}
                  {p.choice === 'RECHECK' ? 'review through' : 'entry'} {stamp(p.expires)}
                </p>
              ))}
          </>
        ) : (
          <p>Awaiting first capture.</p>
        )
      ) : (
        <Evidence key={days} report={data} />
      )}
    </section>
  )
}

export function Evidence({ report: r }: { report: ForwardReport }) {
  const [filter, setFilter] = useState('')
  const key = (g: ForwardReport['groups'][number]) => g.dimension + ' · ' + g.label
  const g = r.groups.find((row) => key(row) === filter) ?? r.groups[0]
  const a = r.account
  return (
    <>
      <p>As of {stamp(r.asOf)} · Simulated, overlapping one-hour windows. Review only.</p>
      <HealthStrip report={r} />
      {r.shadow && <ShadowDesk report={r} study={r.shadow} key={r.symbol + r.days} />}
      {r.rolling && <ReviewMonitor review={r.rolling} />}
      {g && (
        <>
          <select
            className={selectClass}
            aria-label="Market cohort"
            value={key(g)}
            onChange={(e) => setFilter(e.target.value)}
          >
            {r.groups.map((row) => (
              <option key={key(row)}>{key(row)}</option>
            ))}
          </select>
          <p>
            {g.captured} captured · {g.pending} pending · {g.gaps} gaps · <b>{g.paired} paired</b>
          </p>
          {g.audit && <Attribution audit={g.audit} />}
          {g.study && <Study study={g.study} />}
          <p>
            Review minimum · {r.minPairs} pairs, {r.minChanges} changes and no outcome gaps. Net
            gains and drawdown checked at both costs.
          </p>
          <div className="grid grid-cols-[1.4fr_1fr_1fr_1fr] gap-y-2 text-right">
            <span className="text-left">Role</span>
            <span>Fills / Δ</span>
            <span>Net pts</span>
            <span>1.5×</span>
            {g.roles.map((m) => (
              <div
                key={m.name}
                className="col-span-4 grid grid-cols-subgrid border-t border-slate-800 pt-2"
              >
                <b className="text-left text-cyan-200">{m.name}</b>
                <span>
                  {m.fills} / {m.changes}
                </span>
                <span>{fmt(m.mean)}</span>
                <span>{fmt(m.stressed)}</span>
                <span className="col-span-2 text-left text-slate-400">
                  {m.review.replaceAll('_', ' ')}
                </span>
                <span className="text-slate-400">DD {fmt(m.drawdown)}</span>
                <span className="text-slate-400">{fmt(m.stressedDrawdown)}</span>
              </div>
            ))}
          </div>
          <p>Mean per pair · Δ changes vs Technical · DD cumulative point drawdown.</p>
          <div className="border-y border-slate-800 py-2">
            <p>
              Watches {g.watched} · confirmed {g.confirmed}/{g.watchScored} scored
            </p>
            <p>
              Failed breakouts · fragile {g.failedFragile}/{g.fragile} · firm {g.failedFirm}/
              {g.firm}
            </p>
            <p>
              Mean net pts · qualified {fmt(g.qualifiedMean)} ({g.qualified}) · below{' '}
              {fmt(g.belowMean)} ({g.below})
            </p>
          </div>
        </>
      )}
      <h3 className="font-semibold text-slate-100">All cohorts · {r.days} days</h3>
      <p>
        Market plans · {a.plansExpired} expired · {a.invalidated} invalidated
      </p>
      <p>
        My checks · {a.accepted} accepted · {a.rejected} rejected
        <br />
        Missed orders {a.missed} · Paper expired {a.paperExpired}
      </p>
      <p>
        My paper closes ({a.closed}) · mean R<br />
        Recorded {fmt(a.paperR)} · net {fmt(a.netR)} · stressed {fmt(a.stressedR)}
      </p>
      {r.timing && <CheckTiming rows={r.timing} />}
      {r.paths && (
        <details className="border-y border-slate-800 py-2">
          <summary className="cursor-pointer text-cyan-200">My linked checks · all cohorts</summary>
          <p>
            Original verdict → direct or fired plan. Counts are checks, not unique opportunities.
            Opened and closed count recorded orders only. Paper scores are separate.
          </p>
          {!r.paths.length && <p>No linked checks in this window.</p>}
          {r.paths.map((p) => (
            <div
              key={[p.mode, p.route, p.verdict].join('-')}
              className="border-t border-slate-800 py-1"
            >
              <b>
                {p.mode} · {p.verdict} → {p.route}
              </b>
              <p>
                {p.checks} checks · {p.allowed} allowed · {p.opened} opened · {p.closed} closed
              </p>
            </div>
          ))}
        </details>
      )}
      <h3 className="font-semibold text-slate-100">Recent captures · all cohorts</h3>
      {!r.recent.length && <p>Awaiting first capture.</p>}
      {r.recent.map(({ forecast: f, outcome: o, decisionId }) => (
        <details key={f.entry} className="border-t border-slate-800 pt-2">
          <summary className="cursor-pointer">
            {stamp(f.entry)} ·{' '}
            {!o
              ? 'Pending'
              : o.gap
                ? 'Gap'
                : o.failed
                  ? 'Failed breakout'
                  : o.watchConfirmed
                    ? 'Confirmed watch'
                    : 'Scored'}
          </summary>
          <ForecastLine f={f} />
          {f.conviction != null && <p>Frozen conviction · {f.conviction}/5</p>}
          {o?.recheck && (
            <p>
              Shadow reassessment · {o.recheck.state} · {o.recheck.slots} intervals ·{' '}
              {fmt(o.recheck.result?.net ?? null)} net pts
            </p>
          )}
          {decisionId != null && (
            <Link className="underline" to={'/insights/' + decisionId}>
              Open decision #{decisionId}
            </Link>
          )}
        </details>
      ))}
    </>
  )
}

const labels: Record<string, string> = {
  DECLINED: 'AI declined a sweep',
  OPPOSED: 'Opposite directions',
  AI_ONLY: 'AI alone',
  ALIGNED: 'Same direction',
  BOTH_FLAT: 'Both flat',
}
export function Attribution({ audit: a }: { audit: Audit }) {
  return (
    <div className="space-y-2 border-l-2 border-slate-700 pl-2">
      {a.lastEntry == null ? (
        <p>Coverage unknown · waiting for first capture.</p>
      ) : (
        <p>Latest entry window · {stamp(a.lastEntry)}</p>
      )}
      {a.missingSlots != null && (
        <p className={a.missingSlots ? 'text-amber-200' : 'text-slate-400'}>
          {a.missingSlots} uncaptured 5m intervals since first capture in window. Includes possible
          market closures.
        </p>
      )}
      {a.overdue > 0 && (
        <p className="text-amber-200">{a.overdue} unresolved at least two hours after entry</p>
      )}
      <p>
        AI verdicts · {a.absent} absent · {a.declines} declined · {a.directional} directional
      </p>
      <details>
        <summary className="cursor-pointer text-cyan-200">Where did AI help or hurt?</summary>
        {!a.comparisons.length ? (
          <p>Waiting for scored pairs.</p>
        ) : (
          <>
            <p className="my-2">
              Mean net points per scored pair. Positive differences favour AI. Negative differences
              favour Technical.
            </p>
            {a.comparisons.map((c) => (
              <div key={c.kind} className="border-t border-slate-800 py-2">
                <strong>
                  {labels[c.kind] ?? c.kind} · {c.count}
                </strong>
                <p>
                  Technical {fmt(c.technicalMean)} · AI {fmt(c.aiMean)}
                </p>
                <p>
                  AI minus Technical · {fmt(c.delta)} · 1.5× costs {fmt(c.stressedDelta)}
                </p>
                <p className="text-slate-400">
                  Technical wins {c.profitableTechnical} · losses {c.losingTechnical}
                </p>
              </div>
            ))}
          </>
        )}
      </details>
    </div>
  )
}

export function HealthStrip({
  report: r,
  compact = false,
}: {
  report: ForwardReport
  compact?: boolean
}) {
  const h = r.health
  const overall = r.groups.find((g) => g.dimension === 'overall')
  if (!h || !overall) return null
  // Compare clocks on the server. One completed interval of grace for ingestion.
  const delayedBar = h.lastBarClose == null || r.asOf - h.lastBarClose >= 600
  const delayedCapture = h.lastCapture == null || r.asOf - h.lastCapture >= 600
  const status = delayedBar
    ? '5m candles missing or delayed'
    : delayedCapture
      ? 'Capture missing or delayed'
      : h.overdue
        ? 'Resolution overdue'
        : 'Recent capture'
  const when = (v: number | null) => (v == null ? '—' : stamp(v))
  const needed = Math.max(0, r.minPairs - overall.paired)
  const warning = delayedBar || delayedCapture || h.overdue > 0
  if (compact) return warning ? <p className="text-amber-200">{status} · check Evidence</p> : null
  return (
    <section
      aria-label="Forward evidence health"
      className="space-y-1 border-y border-slate-700 py-2 tabular-nums"
    >
      <div className="flex flex-wrap justify-between gap-1">
        <b className={warning ? 'text-amber-200' : 'text-cyan-200'}>{status}</b>
        <span>All cohorts · {r.days}d</span>
      </div>
      {delayedBar ? (
        <p>Check market hours and the candle feed before diagnosing collection.</p>
      ) : delayedCapture ? (
        <p>Recent bars available. Check collector activity and consecutive history.</p>
      ) : null}
      <dl className="grid grid-cols-[auto_1fr] gap-x-2 text-slate-400">
        <dt>5m close</dt>
        <dd className="text-right">{when(h.lastBarClose)}</dd>
        <dt>Capture</dt>
        <dd className="text-right">{when(h.lastCapture)}</dd>
        <dt>AI verdict</dt>
        <dd className="text-right">{when(h.lastVerdict)}</dd>
      </dl>
      <p>
        Awaiting 1h · {h.maturing} | Retry window · {h.retryWindow} | Overdue · {h.overdue}
      </p>
      <p>
        Absent verdicts by source · {h.marketClosed} market closed · {h.noSource} unlinked ·{' '}
        {h.otherAbsent} other
      </p>
      <p>
        {overall.paired} / {r.minPairs} pairs ·{' '}
        {needed ? needed + ' more needed' : 'Pair minimum met'}
      </p>
      <progress
        className="block h-1 w-full accent-cyan-400"
        aria-label="Overall paired evidence"
        value={Math.min(overall.paired, r.minPairs)}
        max={r.minPairs}
      />
      <p className="text-slate-400">
        Market closed includes recorded pauses. Counts describe past captures. Pair count alone
        cannot qualify a strategy.
      </p>
    </section>
  )
}

export function Study({ study: s }: { study: AiStudy }) {
  return (
    <section className="space-y-2">
      <details>
        <summary className="cursor-pointer text-cyan-200">Conviction and net outcomes</summary>
        <p>
          Scored directional reads. Ratings are ordinal. Positive counts use simulated net points.
        </p>
        {!s.bands.length && <p>No scored directional reads.</p>}
        {s.bands.map((b) => (
          <div key={b.rating} className="border-t border-slate-800 py-1">
            <strong>
              {b.rating ? b.rating + '/5' : 'Unrated'} · {b.positive}/{b.count} positive
            </strong>
            <p>
              Mean {fmt(b.mean)} pts · 1.5× {fmt(b.stressed)} · vs Technical {fmt(b.delta)}
            </p>
          </div>
        ))}
      </details>
      <details>
        <summary className="cursor-pointer text-cyan-200">
          Declined sweeps · 15m reassessment
        </summary>
        <p>
          Wait up to three slots for a recorded aligned verdict. Stop on invalidation, opposition or
          an exhausted move. Same one-hour exit. Shadow only.
        </p>
        <p>
          {Object.entries(s.states)
            .map(([key, count]) => key + ' ' + count)
            .join(' · ') || 'No scored declines on sweeps.'}
        </p>
        <p>
          Comparable {s.comparable} · {s.passedWins} positive and {s.avoidedLosses} negative
          immediate outcomes. Legacy and gap rows excluded. Unread means no later verdict.
        </p>
        <p>Mean net points · normal / 1.5× costs</p>
        <p>
          Immediate {fmt(s.immediate)} / {fmt(s.immediateStress)}
          <br />
          Reassess {fmt(s.delayed)} / {fmt(s.delayedStress)}
          <br />
          Stay flat 0 / 0
        </p>
      </details>
    </section>
  )
}

function ReviewMonitor({ review: w }: { review: NonNullable<ForwardReport['rolling']> }) {
  const [selected, setSelected] = useState('')
  const regimes = [...new Set(w.comparisons.map((c) => c.regime).filter(Boolean))]
  const regime = regimes.includes(selected) ? selected : ''
  const rows = w.comparisons.filter((c) => c.regime === regime)
  const declines = rows.filter((c) => c.state === 'DECLINING')
  const sparse = rows.every((c) => c.state === 'SPARSE')
  const incomplete = w.priorResolved !== w.expected || w.recentResolved !== w.expected
  return (
    <details className="border-y border-slate-800 py-2">
      <summary className="cursor-pointer text-cyan-200">
        Rolling review · {regime || 'All regimes'} ·{' '}
        {sparse
          ? 'Collecting evidence'
          : declines.length
            ? declines.length + ' lower means'
            : 'No measured declines'}
      </summary>
      <div className="space-y-2 pt-2">
        <p className={incomplete ? 'text-amber-200' : 'text-slate-300'}>
          {incomplete ? 'Partial coverage' : 'Complete grid'} · prior {w.priorResolved}/{w.expected}{' '}
          · recent {w.recentResolved}/{w.expected}
        </p>
        <p>
          Prior {stamp(w.start)} – {stamp(w.split - 3600)}
          <br />
          Recent {stamp(w.split)} – {stamp(w.end)}
        </p>
        <p>
          All sessions. One hour separates periods. Within each period outcomes overlap. A lower
          mean flags a review at 30+ observations per side. No strategy switches.
        </p>
        <label className="block">
          Review regime
          <select
            className={selectClass}
            value={regime}
            onChange={(e) => setSelected(e.target.value)}
          >
            <option value="">All regimes</option>
            {regimes.map((x) => (
              <option key={x}>{x}</option>
            ))}
          </select>
        </label>
        {!rows.length ? (
          <p>No mature observations yet.</p>
        ) : (
          <>
            {declines.length > 0 && (
              <p className="text-amber-200">
                Review {declines.map((c) => c.role).join(', ')}. Compare sample coverage and
                stressed outcomes before drawing conclusions.
              </p>
            )}
            <div className="overflow-x-auto">
              <table className="w-full text-right tabular-nums text-xs">
                <caption className="pb-2 text-left">
                  Mean net points · stressed points · wins / samples
                </caption>
                <thead>
                  <tr>
                    <th className="text-left">Cohort</th>
                    <th>Prior</th>
                    <th>Recent</th>
                  </tr>
                </thead>
                <tbody>
                  {rows.map((c) => (
                    <tr key={c.role} className="border-t border-slate-800">
                      <th scope="row" className="py-2 text-left font-medium">
                        {c.role}
                        <br />
                        <span
                          className={c.state === 'DECLINING' ? 'text-amber-200' : 'text-slate-400'}
                        >
                          {c.state === 'SPARSE'
                            ? 'Sparse'
                            : c.state === 'DECLINING'
                              ? 'Lower'
                              : 'No decline'}
                        </span>
                      </th>
                      {([c.prior, c.recent] as const).map((p, i) => (
                        <td key={i} className="whitespace-nowrap pl-2">
                          {fmt(p.mean)} · {fmt(p.stressed)}
                          <br />
                          <span className="text-slate-400">
                            {p.wins} / {p.samples}
                          </span>
                        </td>
                      ))}
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
            <p>
              Compare AI with paired technical, and delayed with matched immediate. Verdict and
              target groups show simulated sweep outcomes. Missing reads stay separate from
              declines.
            </p>
          </>
        )}
      </div>
    </details>
  )
}

function CheckTiming({ rows }: { rows: NonNullable<ForwardReport['timing']> }) {
  const labels: Record<string, string> = {
    within_60s: 'Within 60s',
    over_60s: 'Over 60s',
    clock_error: 'Timestamp conflict',
    expired: 'Expired',
    unfilled: 'Unfilled',
    blocked: 'Blocked',
  }
  return (
    <details className="border-y border-slate-800 py-2">
      <summary className="cursor-pointer text-cyan-200">My execution timing · all cohorts</summary>
      <p>
        Checks by source entry window. Plan delays include trigger wait. The 60s split measures
        check to paper activation or exchange open. Repeated checks can share a decision.
      </p>
      {!rows.length && <p>No linked timing observations.</p>}
      {rows.map((p) => (
        <div
          className="border-t border-slate-800 py-2 tabular-nums"
          key={[p.route, p.mode, p.result].join('/')}
        >
          <b>
            {p.mode} · {p.route} · {labels[p.result] ?? p.result} · {p.samples} checks
          </b>
          <p>
            Median seconds · decision to check {fmt(p.decisionCheck)} · decision to{' '}
            {p.mode === 'PAPER' ? 'activation' : 'open'} {fmt(p.decisionFill)}
          </p>
          <p>
            Check to {p.mode === 'PAPER' ? 'activation' : 'open'} p95 · {fmt(p.checkFillP95)} s
          </p>
          <p>
            {p.mode === 'PAPER'
              ? p.paperClosed + ' closed · ' + fmt(p.paperR) + ' R'
              : p.exchangeClosed + ' closed · ' + fmt(p.realized) + ' quote currency'}
          </p>
        </div>
      ))}
    </details>
  )
}
