import { AdaptiveDesk } from './AdaptiveDesk'
import { ShadowDesk } from './ShadowDesk'
import type { Audit, AiStudy } from '../api/forward'
import { useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { Link } from 'react-router'
import { fetchForward, type ForwardReport, type Forecast } from '../api/forward'

/** Where a check's order went, in plain words; demo and real money are separate rows (ADR-0153). */
function orderMode(mode: string): string {
  if (mode === 'PAPER') return 'Paper'
  return mode === 'LIVE' ? 'Real-money orders' : 'Delta orders'
}

/** A number with two decimals, or a dash when unknown. */
const fmt = (v: number | null) => (v == null ? '—' : v.toFixed(2))
/** A direction in plain words: buy, sell, stay out, or no AI answer. */
const side = (v: number | null) =>
  v == null ? 'No answer' : v === 0 ? 'Stay out' : v === 1 ? 'Buy' : 'Sell'
/** Who made a call, in plain words: the backend's "Technical" is the app's code rules. */
const roleName = (role: string) =>
  role === 'Technical' ? 'Code rules' : role === 'Delayed' ? 'Second look' : role

/** Unix seconds as a local date and time. */
const stamp = (v: number) => new Date(v * 1000).toLocaleString()
const selectClass = 'w-full rounded border border-slate-700 bg-slate-950 p-2 text-slate-200'

/**
 * One recorded moment in plain words: which setup the code saw (stop-hunt reversal, breakout or
 * just watching), which way, what the AI said, and whether the usual move was big enough to pay
 * the target plus costs.
 */
export function ForecastLine({ f }: { f: Forecast }) {
  const direction = f.sweep || f.breakout || f.watch
  const room = direction > 0 ? f.up : direction < 0 ? f.down : null
  const needed = f.target + f.friction
  return (
    <div className="space-y-1 text-xs text-slate-300">
      <div className="flex flex-wrap justify-between gap-1 text-cyan-200">
        <b>
          {f.sweep
            ? 'Stop-hunt reversal'
            : f.breakout
              ? 'Breakout'
              : f.watch
                ? 'Watching'
                : 'No setup'}{' '}
          · {side(direction)}
        </b>
        <span>AI · {side(f.ai)}</span>
      </div>
      <p>
        {f.session} · {f.regime}{' '}
        {f.breakout !== 0 && (f.fragile ? ' · Weak breakout' : ' · Strong breakout')}
      </p>
      <p>
        Usual move {fmt(room)} pts, needs {fmt(needed)} ·{' '}
        {room == null ? 'Not rated' : room >= needed ? 'Big enough' : 'Too small'}
      </p>
      <p className="text-slate-400">
        Target {fmt(f.target)} pts + costs {fmt(f.friction)} pts · based on the last 24 hours
      </p>
    </div>
  )
}

/**
 * Live practice record (Forward evidence): what the code and the AI said at each recorded moment
 * and how it turned out, with no orders placed. Written for a trader, not a researcher (R18
 * plain-language pass): "groups" instead of cohorts, "side-by-side checks" instead of pairs,
 * "50% higher costs" instead of stressed.
 *
 * @param symbol instrument
 * @param compact the small version shown next to the chart
 */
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
          {compact ? 'Latest practice call' : 'Practice record (no orders)'}
        </strong>
        {!compact && (
          <select
            aria-label="Period"
            className="bg-slate-900 p-1"
            value={days}
            onChange={(e) => setDays(Number(e.target.value))}
          >
            {[7, 14, 30].map((n) => (
              <option key={n} value={n}>
                Last {n} days
              </option>
            ))}
          </select>
        )}
      </header>
      {error || (data && (data.symbol !== symbol || data.days !== days || !data.recent)) ? (
        <p>The practice record is not available right now.</p>
      ) : !data ? (
        <p>Loading…</p>
      ) : compact ? (
        latest ? (
          <>
            <HealthStrip report={data} compact />
            <p>
              {latest.forecast.entry < data.asOf ? 'Entry time passed' : 'Entry time'} ·{' '}
              {stamp(latest.forecast.entry)}
            </p>
            <ForecastLine f={latest.forecast} />
            {data.shadow?.queue
              .filter((p) => p.choice !== 'PASS')
              .map((p) => (
                <p key={p.entry} className="text-xs text-cyan-200">
                  Practice pick · {CHOICE[p.choice] ?? p.choice} · {side(p.side)} ·{' '}
                  {p.choice === 'RECHECK' ? 'second look until' : 'entry'} {stamp(p.expires)}
                </p>
              ))}
          </>
        ) : (
          <p>Nothing recorded yet.</p>
        )
      ) : (
        <Evidence key={days} report={data} />
      )}
    </section>
  )
}

/** Plain names of the practice ranking's picks. */
const CHOICE: Record<string, string> = {
  TAKE: 'Take',
  WATCH: 'Watch',
  RECHECK: 'Second look',
  PASS: 'Pass',
}

/**
 * The full practice record for one instrument: health, practice ranking, recent vs earlier, one
 * group's numbers, totals and recent moments.
 */
export function Evidence({ report: r }: { report: ForwardReport }) {
  const [filter, setFilter] = useState('')
  const key = (g: ForwardReport['groups'][number]) => g.dimension + ' · ' + g.label
  const g = r.groups.find((row) => key(row) === filter) ?? r.groups[0]
  const a = r.account
  return (
    <>
      <p>
        As of {stamp(r.asOf)}. Practice only: each moment is followed for one hour on paper, and
        those hours can overlap. Nothing here places an order.
      </p>
      <HealthStrip report={r} />
      {r.shadow && <ShadowDesk report={r} study={r.shadow} key={r.symbol + r.days} />}
      {r.adaptive && (
        <AdaptiveDesk study={r.adaptive} minimum={r.minPairs} changes={r.minChanges} />
      )}
      {r.rolling && <ReviewMonitor review={r.rolling} />}
      {g && (
        <>
          <select
            className={selectClass}
            aria-label="Market group"
            value={key(g)}
            onChange={(e) => setFilter(e.target.value)}
          >
            {r.groups.map((row) => (
              <option key={key(row)}>{key(row)}</option>
            ))}
          </select>
          <p>
            {g.captured} recorded · {g.pending} still running · {g.gaps} missing data ·{' '}
            <b>{g.paired} side-by-side</b>
          </p>
          {g.audit && <Attribution audit={g.audit} />}
          {g.study && <Study study={g.study} />}
          <p>
            To judge a rule we need at least {r.minPairs} side-by-side checks, {r.minChanges} times
            where the rule changed the call, and no missing results. Profit and worst dip are
            checked with normal and with 50% higher costs.
          </p>
          <div className="grid grid-cols-[1.4fr_1fr_1fr_1fr] gap-y-2 text-right">
            <span className="text-left">Who decided</span>
            <span>Trades / changed</span>
            <span>Avg pts</span>
            <span>Costs +50%</span>
            {g.roles.map((m) => (
              <div
                key={m.name}
                className="col-span-4 grid grid-cols-subgrid border-t border-slate-800 pt-2"
              >
                <b className="text-left text-cyan-200">{roleName(m.name)}</b>
                <span>
                  {m.fills} / {m.changes}
                </span>
                <span>{fmt(m.mean)}</span>
                <span>{fmt(m.stressed)}</span>
                <span className="col-span-2 text-left text-slate-400">
                  {m.review.replaceAll('_', ' ')}
                </span>
                <span className="text-slate-400">Worst dip {fmt(m.drawdown)}</span>
                <span className="text-slate-400">{fmt(m.stressedDrawdown)}</span>
              </div>
            ))}
          </div>
          <p>
            Average points per side-by-side check. "Changed" counts the times it decided differently
            from the code rules. Worst dip is the biggest fall in points along the way.
          </p>
          <div className="border-y border-slate-800 py-2">
            <p>
              Watched {g.watched} · turned out right {g.confirmed} of {g.watchScored} finished
            </p>
            <p>
              Breakouts that failed · weak {g.failedFragile} of {g.fragile} · strong {g.failedFirm}{' '}
              of {g.firm}
            </p>
            <p>
              Average points · when the move was big enough {fmt(g.qualifiedMean)} ({g.qualified}) ·
              when too small {fmt(g.belowMean)} ({g.below})
            </p>
          </div>
        </>
      )}
      <h3 className="font-semibold text-slate-100">All groups · last {r.days} days</h3>
      <p>
        AI plans · {a.plansExpired} ran out of time · {a.invalidated} cancelled by the market
      </p>
      <p>
        Your account's safety checks · {a.accepted} let through · {a.rejected} stopped
        <br />
        Orders missed {a.missed} · paper trades that ran out of time {a.paperExpired}
      </p>
      <p>
        Your closed paper trades ({a.closed}) · average R (R = the amount risked)
        <br />
        As recorded {fmt(a.paperR)} · after costs {fmt(a.netR)} · with 50% higher costs{' '}
        {fmt(a.stressedR)}
      </p>
      {r.timing && <CheckTiming rows={r.timing} />}
      {r.paths && (
        <details className="border-y border-slate-800 py-2">
          <summary className="cursor-pointer text-cyan-200">
            What happened after each AI call · all groups
          </summary>
          <p>
            The AI's first answer, then whether it went straight in or waited for a price. One idea
            can be checked more than once. Opened and closed count real orders only; paper results
            are separate.
          </p>
          {!r.paths.length && <p>Nothing in this period.</p>}
          {r.paths.map((p) => (
            <div
              key={[p.mode, p.route, p.verdict].join('-')}
              className="border-t border-slate-800 py-1"
            >
              <b>
                {orderMode(p.mode)} · {p.verdict} → {p.route}
              </b>
              <p>
                {p.checks} checked · {p.allowed} let through · {p.opened} opened · {p.closed} closed
              </p>
            </div>
          ))}
        </details>
      )}
      <h3 className="font-semibold text-slate-100">Recent moments · all groups</h3>
      {!r.recent.length && <p>Nothing recorded yet.</p>}
      {r.recent.map(({ forecast: f, outcome: o, decisionId }) => (
        <details key={f.entry} className="border-t border-slate-800 pt-2">
          <summary className="cursor-pointer">
            {stamp(f.entry)} ·{' '}
            {!o
              ? 'Still running'
              : o.gap
                ? 'Missing data'
                : o.failed
                  ? 'Breakout failed'
                  : o.watchConfirmed
                    ? 'Watch turned out right'
                    : 'Finished'}
          </summary>
          <ForecastLine f={f} />
          {f.conviction != null && <p>AI confidence at the time · {f.conviction}/5</p>}
          {o?.recheck && (
            <p>
              Second look · {o.recheck.state.replaceAll('_', ' ').toLowerCase()} · after{' '}
              {o.recheck.slots} × 15 min · {fmt(o.recheck.result?.net ?? null)} pts after costs
            </p>
          )}
          {decisionId != null && (
            <Link className="underline" to={'/insights/' + decisionId}>
              Open the AI call #{decisionId}
            </Link>
          )}
        </details>
      ))}
    </>
  )
}

/** Plain names of how the AI and the code rules compared. */
const labels: Record<string, string> = {
  DECLINED: 'AI said no to a stop-hunt reversal',
  OPPOSED: 'AI and code pointed opposite ways',
  AI_ONLY: 'Only the AI wanted a trade',
  ALIGNED: 'AI and code agreed',
  BOTH_FLAT: 'Both stayed out',
}

/** How complete the record is, and where the AI helped or hurt compared with the code rules. */
export function Attribution({ audit: a }: { audit: Audit }) {
  return (
    <div className="space-y-2 border-l-2 border-slate-700 pl-2">
      {a.lastEntry == null ? (
        <p>Nothing recorded yet, so we cannot tell what is missing.</p>
      ) : (
        <p>Latest recorded moment · {stamp(a.lastEntry)}</p>
      )}
      {a.missingSlots != null && (
        <p className={a.missingSlots ? 'text-amber-200' : 'text-slate-400'}>
          {a.missingSlots} missing 5-minute moments since the first one in this period (some may be
          market closures).
        </p>
      )}
      {a.overdue > 0 && (
        <p className="text-amber-200">
          {a.overdue} still without a result two hours after the entry time
        </p>
      )}
      <p>
        AI answers · {a.absent} no answer · {a.declines} said no · {a.directional} said buy or sell
      </p>
      <details>
        <summary className="cursor-pointer text-cyan-200">Where did the AI help or hurt?</summary>
        {!a.comparisons.length ? (
          <p>No finished side-by-side checks yet.</p>
        ) : (
          <>
            <p className="my-2">
              Average points after costs per finished check. Above zero, the AI did better than the
              code rules; below zero, worse.
            </p>
            {a.comparisons.map((c) => (
              <div key={c.kind} className="border-t border-slate-800 py-2">
                <strong>
                  {labels[c.kind] ?? c.kind} · {c.count}
                </strong>
                <p>
                  Code rules {fmt(c.technicalMean)} · AI {fmt(c.aiMean)}
                </p>
                <p>
                  AI better by {fmt(c.delta)} · with 50% higher costs {fmt(c.stressedDelta)}
                </p>
                <p className="text-slate-400">
                  Code rules won {c.profitableTechnical} · lost {c.losingTechnical}
                </p>
              </div>
            ))}
          </>
        )}
      </details>
    </div>
  )
}

/** Whether the practice record is being kept up to date, and how far it is from enough checks. */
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
    ? '5-minute candles missing or late'
    : delayedCapture
      ? 'Recording missing or late'
      : h.overdue
        ? 'Results overdue'
        : 'Up to date'
  const when = (v: number | null) => (v == null ? '—' : stamp(v))
  const needed = Math.max(0, r.minPairs - overall.paired)
  const warning = delayedBar || delayedCapture || h.overdue > 0
  if (compact) return warning ? <p className="text-amber-200">{status} · see Evidence</p> : null
  return (
    <section
      aria-label="Practice record health"
      className="space-y-1 border-y border-slate-700 py-2 tabular-nums"
    >
      <div className="flex flex-wrap justify-between gap-1">
        <b className={warning ? 'text-amber-200' : 'text-cyan-200'}>{status}</b>
        <span>All groups · last {r.days} days</span>
      </div>
      {delayedBar ? (
        <p>Check whether the market is open and the candles are arriving first.</p>
      ) : delayedCapture ? (
        <p>Candles are arriving, but moments are not being recorded. Check the app is running.</p>
      ) : null}
      <dl className="grid grid-cols-[auto_1fr] gap-x-2 text-slate-400">
        <dt>Last 5-minute candle</dt>
        <dd className="text-right">{when(h.lastBarClose)}</dd>
        <dt>Last recorded</dt>
        <dd className="text-right">{when(h.lastCapture)}</dd>
        <dt>Last AI answer</dt>
        <dd className="text-right">{when(h.lastVerdict)}</dd>
      </dl>
      <p>
        Within their hour · {h.maturing} | Being retried · {h.retryWindow} | Overdue · {h.overdue}
      </p>
      <p>
        No AI answer because · {h.marketClosed} market closed · {h.noSource} no AI call found ·{' '}
        {h.otherAbsent} other
      </p>
      <p>
        {overall.paired} of {r.minPairs} side-by-side checks ·{' '}
        {needed ? needed + ' more needed' : 'enough to judge'}
      </p>
      <progress
        className="block h-1 w-full accent-cyan-400"
        aria-label="Side-by-side checks so far"
        value={Math.min(overall.paired, r.minPairs)}
        max={r.minPairs}
      />
      <p className="text-slate-400">
        "Market closed" includes pauses. Counts are about the past. Enough checks alone does not
        make a rule good.
      </p>
    </section>
  )
}

/** Whether the AI's confidence meant anything, and what a second look at "no" answers did. */
export function Study({ study: s }: { study: AiStudy }) {
  return (
    <section className="space-y-2">
      <details>
        <summary className="cursor-pointer text-cyan-200">
          Did higher AI confidence do better?
        </summary>
        <p>
          Finished buy or sell calls, grouped by the AI's confidence. A higher number only means
          more confident, not twice as good. "Made money" uses paper points after costs.
        </p>
        {!s.bands.length && <p>No finished buy or sell calls.</p>}
        {s.bands.map((b) => (
          <div key={b.rating} className="border-t border-slate-800 py-1">
            <strong>
              {b.rating ? b.rating + '/5' : 'No rating'} · {b.positive} of {b.count} made money
            </strong>
            <p>
              Average {fmt(b.mean)} pts · with 50% higher costs {fmt(b.stressed)} · vs code rules{' '}
              {fmt(b.delta)}
            </p>
          </div>
        ))}
      </details>
      <details>
        <summary className="cursor-pointer text-cyan-200">
          When the AI said no to a stop-hunt reversal · second look 15 minutes later
        </summary>
        <p>
          Up to three more AI reads, 15 minutes apart, waiting for it to agree. It gives up if the
          setup breaks, the AI points the other way or the move is already done. Same one-hour exit.
          Practice only.
        </p>
        <p>
          {Object.entries(s.states)
            .map(([key, count]) => key + ' ' + count)
            .join(' · ') || 'No finished "no" answers on stop-hunt reversals.'}
        </p>
        <p>
          Comparable {s.comparable} · going in at once would have won {s.passedWins} and lost{' '}
          {s.avoidedLosses}. Old and incomplete records left out. "Unread" means the AI did not
          answer again.
        </p>
        <p>Average points after costs · normal / with 50% higher costs</p>
        <p>
          Go in at once {fmt(s.immediate)} / {fmt(s.immediateStress)}
          <br />
          Second look {fmt(s.delayed)} / {fmt(s.delayedStress)}
          <br />
          Stay out 0 / 0
        </p>
      </details>
    </section>
  )
}

/** Recent period against the earlier one, per market kind, to spot a rule that got worse. */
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
        Recent vs earlier · {regime || 'All market kinds'} ·{' '}
        {sparse
          ? 'Still collecting'
          : declines.length
            ? declines.length + ' got worse'
            : 'Nothing got worse'}
      </summary>
      <div className="space-y-2 pt-2">
        <p className={incomplete ? 'text-amber-200' : 'text-slate-300'}>
          {incomplete ? 'Some results missing' : 'All results in'} · earlier {w.priorResolved} of{' '}
          {w.expected} · recent {w.recentResolved} of {w.expected}
        </p>
        <p>
          Earlier {stamp(w.start)} – {stamp(w.split - 3600)}
          <br />
          Recent {stamp(w.split)} – {stamp(w.end)}
        </p>
        <p>
          All sessions. One hour sits between the two periods; inside each, results can overlap. A
          lower average is flagged once both sides have 30 or more results. Nothing is switched
          automatically.
        </p>
        <label className="block">
          Market kind
          <select
            className={selectClass}
            value={regime}
            onChange={(e) => setSelected(e.target.value)}
          >
            <option value="">All market kinds</option>
            {regimes.map((x) => (
              <option key={x}>{x}</option>
            ))}
          </select>
        </label>
        {!rows.length ? (
          <p>No finished results yet.</p>
        ) : (
          <>
            {declines.length > 0 && (
              <p className="text-amber-200">
                Worth a look: {declines.map((c) => roleName(c.role)).join(', ')}. Check how many
                results each side has and the 50% higher costs numbers before deciding anything.
              </p>
            )}
            <div className="overflow-x-auto">
              <table className="w-full text-right tabular-nums text-xs">
                <caption className="pb-2 text-left">
                  Average points after costs · with 50% higher costs · wins of results
                </caption>
                <thead>
                  <tr>
                    <th className="text-left">Group</th>
                    <th>Earlier</th>
                    <th>Recent</th>
                  </tr>
                </thead>
                <tbody>
                  {rows.map((c) => (
                    <tr key={c.role} className="border-t border-slate-800">
                      <th scope="row" className="py-2 text-left font-medium">
                        {roleName(c.role)}
                        <br />
                        <span
                          className={c.state === 'DECLINING' ? 'text-amber-200' : 'text-slate-400'}
                        >
                          {c.state === 'SPARSE'
                            ? 'Too few'
                            : c.state === 'DECLINING'
                              ? 'Worse'
                              : 'Not worse'}
                        </span>
                      </th>
                      {([c.prior, c.recent] as const).map((p, i) => (
                        <td key={i} className="whitespace-nowrap pl-2">
                          {fmt(p.mean)} · {fmt(p.stressed)}
                          <br />
                          <span className="text-slate-400">
                            {p.wins} of {p.samples}
                          </span>
                        </td>
                      ))}
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
            <p>
              Compare the AI with the code rules on the same moments, and a second look with going
              in at once. Groups by AI answer and target show paper results of stop-hunt reversals.
              A missing AI answer is never counted as a "no".
            </p>
          </>
        )}
      </div>
    </details>
  )
}

/** How long it took from an AI call to your account acting on it. */
function CheckTiming({ rows }: { rows: NonNullable<ForwardReport['timing']> }) {
  const labels: Record<string, string> = {
    within_60s: 'Within a minute',
    over_60s: 'Over a minute',
    clock_error: 'Times do not add up',
    expired: 'Ran out of time',
    unfilled: 'Not filled',
    blocked: 'Stopped by a safety check',
  }
  return (
    <details className="border-y border-slate-800 py-2">
      <summary className="cursor-pointer text-cyan-200">
        How fast your account acted · all groups
      </summary>
      <p>
        Time from the AI call to your account's safety check, and on to the paper trade starting or
        the real order opening. Waiting for a trigger price counts as time too. One AI call can be
        checked more than once.
      </p>
      {!rows.length && <p>Nothing timed in this period.</p>}
      {rows.map((p) => (
        <div
          className="border-t border-slate-800 py-2 tabular-nums"
          key={[p.route, p.mode, p.result].join('/')}
        >
          <b>
            {orderMode(p.mode)} · {p.route.toLowerCase()} · {labels[p.result] ?? p.result} ·{' '}
            {p.samples} checks
          </b>
          <p>
            Typical seconds · AI call to check {fmt(p.decisionCheck)} · AI call to{' '}
            {p.mode === 'PAPER' ? 'paper start' : 'order open'} {fmt(p.decisionFill)}
          </p>
          <p>
            Check to {p.mode === 'PAPER' ? 'paper start' : 'order open'}, slowest 1 in 20 ·{' '}
            {fmt(p.checkFillP95)} s
          </p>
          <p>
            {p.mode === 'PAPER'
              ? p.paperClosed + ' closed · ' + fmt(p.paperR) + ' R'
              : p.exchangeClosed + ' closed · ' + fmt(p.realized) + ' USD'}
          </p>
        </div>
      ))}
    </details>
  )
}
