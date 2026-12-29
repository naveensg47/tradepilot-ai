import { AccountPicker } from './AccountPicker'
import { useAccountChoice } from '../hooks/useAccountChoice'
import { tradePath } from '../lib/trades'
import { wonCount, wonShare } from '../lib/money'
import { useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { Link } from 'react-router'
import { getAuthJson } from '../api/http'
import { useAutopilotStatus } from '../hooks/useAutopilotStatus'
import {
  coverage,
  performance,
  comparison,
  type Audit,
  type Trial,
  type Fill,
} from '../lib/decisionAudit'
import './decisionAudit.css'

const date = new Intl.DateTimeFormat('en-GB', {
  timeZone: 'Asia/Kolkata',
  day: '2-digit',
  month: 'short',
  hour: '2-digit',
  minute: '2-digit',
  hourCycle: 'h23',
})
const when = (s?: number | null) => (s == null ? '—' : date.format(new Date(s * 1000)))
const num = (n: number | null) => (n === null ? '—' : n.toFixed(2))
const words = (s?: string | null) => s?.toLowerCase().replaceAll('_', ' ') ?? '—'
const side = (n: number) => (n === 1 ? 'Long' : n === -1 ? 'Short' : 'Flat')
const tone = (n: number | null) => (n === null || n === 0 ? '' : n > 0 ? 'da-up' : 'da-down')
const state: Record<string, string> = {
  NO_BAR: 'Missing candle',
  NO_READ: 'Missing decision',
  LATE: 'Late read',
  RECORDED: 'Recorded',
  PENDING: 'Awaiting read',
}
export function DecisionAudit() {
  const [open, setOpen] = useState(false)
  const [symbol, setSymbol] = useState('BTCUSD')
  const [days, setDays] = useState(1)
  return (
    <section className="surface da" aria-label="Decision audit">
      <div className="da-nav">
        <button aria-expanded={open} onClick={() => setOpen(!open)}>
          {open ? '−' : '+'} Decision audit
        </button>
        {open ? (
          <>
            <select
              aria-label="Audit market"
              value={symbol}
              onChange={(e) => setSymbol(e.target.value)}
            >
              <option value="BTCUSD">Bitcoin</option>
              <option value="XAUTUSD">Gold</option>
            </select>
            <select
              aria-label="Audit window"
              value={days}
              onChange={(e) => setDays(Number(e.target.value))}
            >
              <option value={1}>Today · IST</option>
              <option value={7}>7 days · IST</option>
            </select>
          </>
        ) : (
          <span>Coverage · Shadow replay · Trade outcomes</span>
        )}
      </div>
      {open && <AuditPanel key={symbol + days} symbol={symbol} days={days} />}
    </section>
  )
}
function AuditPanel({ symbol, days }: { symbol: string; days: number }) {
  const choice = useAccountChoice()
  return (
    <>
      <AccountPicker choice={choice} />
      {choice.account ? (
        <VenueAudit key={choice.account} account={choice.account} days={days} symbol={symbol} />
      ) : (
        <p>{choice.ready ? 'Choose an account to review.' : 'Checking account…'}</p>
      )}
    </>
  )
}
function VenueAudit({ symbol, days, account }: { symbol: string; days: number; account: string }) {
  const report = useQuery({
    queryKey: ['decision-audit', symbol, days, account],
    queryFn: () =>
      getAuthJson<Audit>(
        '/api/v1/reports/decision-audit?symbol=' + symbol + '&days=' + days + '&venue=' + account,
      ),
    refetchInterval: 60000,
    retry: false,
  })
  const status = useAutopilotStatus()
  const [view, setView] = useState('Shadow replay')
  if (report.isError)
    return (
      <p role="alert">
        Decision history unavailable. Check the backend connection.{' '}
        <button onClick={() => void report.refetch()}>Retry</button>
      </p>
    )
  if (!report.data) return <p>Reading the decision log…</p>
  const a = report.data,
    c = coverage(a.slots),
    s = status.isError ? undefined : status.data
  const tick = s?.latency.lastTickAgeMs[symbol]
  return (
    <>
      <div className="da-health">
        <strong>
          {!s
            ? 'Account status unknown'
            : s.state !== 'ACTIVE'
              ? words(s.state)
              : s.latency.state === 'PAUSED'
                ? 'Price feed paused'
                : tick == null
                  ? 'No price tick'
                  : c.latest?.gate === 'AI_UNAVAILABLE'
                    ? 'AI unavailable'
                    : c.latest?.state !== 'RECORDED'
                      ? 'Analysis degraded'
                      : 'Reads current'}
        </strong>
        <span>
          Current autopilot {s?.mode} ·{' '}
          {s?.reasons.join(' · ') || s?.latency.reason || state[c.latest?.state ?? 'PENDING']}
        </span>
        <span>
          Tick age {tick == null ? 'unknown' : Math.round(tick / 1000) + 's'} · Snapshot{' '}
          {when(a.asOf)} IST
        </span>
      </div>
      <div className="da-strip">
        <span>
          5m coverage{' '}
          <b>
            {c.due ? Math.round((1000 * c.good) / c.due) / 10 + '%' : '—'} · {c.good}/{c.due}
          </b>
        </span>
        <span>
          Last stored close <b>{when(c.bar?.time)}</b>
        </span>
        <span>
          Last timely read <b>{when(c.last?.decided)}</b>
        </span>
        <span>
          Next grid close <b>{when(a.nextClose)}</b>
        </span>
      </div>
      <nav className="da-nav" aria-label="Audit views">
        {['Shadow replay', 'Decision timeline', 'Trade outcomes'].map((v) => (
          <button key={v} aria-pressed={view === v} onClick={() => setView(v)}>
            {v}
          </button>
        ))}
      </nav>
      {view === 'Shadow replay' ? (
        <Replay data={a} />
      ) : view === 'Trade outcomes' ? (
        <Outcomes fills={a.fills} />
      ) : (
        <Timeline data={a} />
      )}
    </>
  )
}
function Timeline({ data }: { data: Audit }) {
  const c = coverage(data.slots)
  return (
    <>
      <p>
        {c.due - c.good} missing or late slots. The newest unresolved close has one interval to
        arrive. Coverage counts scheduled five-minute reads, excluding plan triggers. AI calls may
        intentionally run less often. Gaps do not establish their cause.
      </p>
      <div className="da-scroll">
        {c.gaps.toReversed().map((g) => (
          <p key={g.start}>
            <strong>{state[g.state]}</strong> · {when(g.start)} – {when(g.end)} · {g.count} slots
          </p>
        ))}
      </div>
      <div className="da-scroll">
        <table>
          <thead>
            <tr>
              <th>Close IST</th>
              <th>Read</th>
              <th>AI</th>
              <th>Gate</th>
              <th>Delay</th>
            </tr>
          </thead>
          <tbody>
            {data.slots.toReversed().map((r) => (
              <tr key={r.time}>
                <td>
                  {r.id ? <Link to={'/insights/' + r.id}>{when(r.time)}</Link> : when(r.time)}
                </td>
                <td>{state[r.state]}</td>
                <td>{r.ai === null ? 'No verdict' : r.ai === 0 ? 'Declined' : side(r.ai)}</td>
                <td>{words(r.gate)}</td>
                <td>{r.decided === null ? '—' : r.decided - r.time + 's'}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
    </>
  )
}
function Replay({ data: a }: { data: Audit }) {
  const [filter, setFilter] = useState('ALL')
  const [selected, setSelected] = useState<number>()
  const [route, setRoute] = useState('Direct')
  const [regime, setRegime] = useState('ALL')
  const routeTrials = a.trials.filter(
    (t) => t.watch.gate.startsWith('PLAN_') === (route === 'Plans'),
  )
  const cohort = routeTrials.filter((t) => regime === 'ALL' || t.watch.regime === regime)
  const trials = cohort.filter((t) => filter === 'ALL' || t.state === filter)
  const trial = trials.find((t) => t.watch.decisionId === selected) ?? trials[0]
  const result = comparison(cohort)
  return (
    <>
      <p>
        {a.eligible} eligible skips · {a.exposed} excluded for open exposure · {a.unavailable}{' '}
        without usable inputs · {a.trials.length} reviewed
      </p>
      <div className="da-nav">
        {['Direct', 'Plans'].map((r) => (
          <button
            key={r}
            aria-pressed={route === r}
            onClick={() => {
              setRoute(r)
              setRegime('ALL')
              setFilter('ALL')
              setSelected(undefined)
            }}
          >
            {r === 'Direct' ? 'Scheduled skips' : 'Blocked triggers'}
          </button>
        ))}
        <span>
          {cohort.length} observations ·{' '}
          {cohort.filter((t) => ['WATCHING', 'CONFIRMING', 'TRACKING'].includes(t.state)).length}{' '}
          pending
        </span>
      </div>
      <p>
        Cohort mean in points · Original skip {result.n ? '0.00' : '—'} · Recovery{' '}
        <b className={tone(result.net)}>{num(result.net)}</b> · 1.5× costs {num(result.stress)} ·{' '}
        {result.wins}/{result.n} positive. Scored entries only. Overlapping simulations, no orders.
      </p>
      <div className="da-body">
        <div>
          <select
            aria-label="Replay regime"
            value={regime}
            onChange={(e) => {
              setRegime(e.target.value)
              setFilter('ALL')
            }}
          >
            <option value="ALL">All regimes</option>
            {[
              ...new Set([
                ...routeTrials.map((t) => t.watch.regime),
                ...(regime === 'ALL' ? [] : [regime]),
              ]),
            ].map((r) => (
              <option key={r} value={r}>
                {words(r)}
              </option>
            ))}
          </select>
          <select
            aria-label="Replay state"
            value={filter}
            onChange={(e) => setFilter(e.target.value)}
          >
            <option value="ALL">All states</option>
            {[
              ...new Set([...cohort.map((t) => t.state), ...(filter === 'ALL' ? [] : [filter])]),
            ].map((k) => (
              <option key={k} value={k}>
                {words(k)}
              </option>
            ))}
          </select>
          <div className="da-list">
            {trials.map((t) => (
              <button
                key={t.watch.decisionId}
                aria-pressed={t === trial}
                onClick={() => setSelected(t.watch.decisionId)}
              >
                {when(t.watch.source)} · {words(t.state)}
                <br />
                {words(t.watch.gate)} <span className={tone(t.net)}>{num(t.net)}</span>
              </button>
            ))}
          </div>
        </div>
        {trial ? (
          <div>
            <p>
              <strong>
                {words(trial.watch.regime)} · {side(trial.side)}
              </strong>{' '}
              ·{' '}
              {trial.watch.prior * trial.side < 0 && trial.entry !== null
                ? 'Original direction invalidated in shadow'
                : words(trial.watch.gate)}
            </p>
            {trial.state === 'GAP' ? <p>Incomplete path. No score.</p> : <PathChart t={trial} />}
            <p>
              <Link to={'/insights/' + trial.watch.decisionId}>Read #{trial.watch.decisionId}</Link>{' '}
              · Anchor {when(trial.watch.source)} · Break {when(trial.trigger)} · Entry{' '}
              {when(trial.entry)}
            </p>
            <p>
              Level {num(trial.level || null)} · Entry {num(trial.price)} · Stop {num(trial.stop)} ·
              Target distance from break {trial.watch.target} · Net {num(trial.net)} · Stress{' '}
              {num(trial.stressed)}
            </p>
          </div>
        ) : (
          <p>No matching observations. Missing evidence is unscored.</p>
        )}
      </div>
      <p>
        Shadow only. Blocked triggers use the first grid close after the veto. Direct reads use
        their own candle close. Three candles define the range. A close outside must hold for
        another bar. The study rejects spent moves and requires stressed reward to cover risk. It
        never changes a pending plan.
      </p>
    </>
  )
}
function PathChart({ t }: { t: Trial }) {
  const bars = t.bars
  if (!bars.length) return null
  const hi = Math.max(...bars.map((b) => b.high)),
    lo = Math.min(...bars.map((b) => b.low))
  const y = (v: number) => 174 - (148 * (v - lo)) / (hi - lo || 1)
  return (
    <svg viewBox="0 0 600 211" role="img" aria-label="Five-minute market candles around the skip">
      {[hi, (hi + lo) / 2, lo].map((v, i) => (
        <g key={i}>
          <path d={'M4 ' + y(v) + 'h506'} stroke="#334155" />
          <text x="516" y={y(v) + 4}>
            {num(v)}
          </text>
        </g>
      ))}
      {t.level > 0 && (
        <path d={'M4 ' + y(t.level) + 'h506'} stroke="#fbbf24" strokeDasharray="5 3" />
      )}
      {bars.map((b, i) => {
        const x = 17 + i * 29
        return (
          <g key={b.time} color={b.close >= b.open ? '#34d399' : '#fb7185'}>
            <title>
              {when(b.time)} O {b.open} H {b.high} L {b.low} C {b.close}
            </title>
            <path stroke="currentColor" d={'M' + x + ' ' + y(b.low) + 'V' + y(b.high)} />
            <rect
              x={x - 7}
              y={y(Math.max(b.close, b.open))}
              width="14"
              height={Math.max(1, Math.abs(y(b.open) - y(b.close)))}
              fill="currentColor"
            />
            {i % 4 === 0 && (
              <text x={x - 15} y="199">
                {when(b.time).slice(-5)}
              </text>
            )}
            {(b.time === t.watch.source || b.time === t.entry) && (
              <text x={x - 14} y="14">
                {b.time === t.entry ? 'Entry' : 'Skip'}
              </text>
            )}
          </g>
        )
      })}
    </svg>
  )
}
function Outcomes({ fills }: { fills: Fill[] }) {
  const [detail, setDetail] = useState(false)
  if (!fills.length) return <p>No closed trades with valid timing in this window.</p>
  return (
    <>
      <p>
        Closed trades · USD after fees · Drawdown from each group’s running peak, starting at zero.
        Small samples are descriptive.
      </p>
      <label>
        <input type="checkbox" checked={detail} onChange={(e) => setDetail(e.target.checked)} />{' '}
        Split by regime, style and side
      </label>
      <div className="da-scroll">
        <table>
          <thead>
            <tr>
              {[
                'Venue · strategy',
                'Wins',
                'Net',
                'Fees',
                'Mean / trade',
                'Mean win',
                'Mean loss',
                'Max DD',
                'Mean delay',
              ].map((h) => (
                <th key={h}>{h}</th>
              ))}
            </tr>
          </thead>
          <tbody>
            {performance(fills, detail).map((g) => (
              <tr key={g.key}>
                <td>{words(g.key)}</td>
                <td>
                  {wonShare({ wins: g.wins, count: g.n })} ·{' '}
                  {wonCount({ wins: g.wins, count: g.n })}
                </td>
                <td className={tone(g.net)}>{num(g.net)}</td>
                <td>{num(g.fees)}</td>
                <td>{num(g.expectancy)}</td>
                <td>{num(g.avgWin)}</td>
                <td>{num(g.avgLoss)}</td>
                <td>{num(g.dd)}</td>
                <td>{num(g.delay)}s</td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
      <p>
        Delay runs from decision to fill. Favourable and adverse points use the original signal and
        complete five-minute candles inside the position. Fill moves use venue prices. Positive
        entry drift means a worse fill after any recorded venue adjustment. After exit measures the
        next three full candles in the original direction. A dash means unavailable.
      </p>
      <div className="da-scroll">
        <table>
          <thead>
            <tr>
              {[
                'Opened IST',
                'Venue',
                'Side',
                'Delay',
                'Entry drift',
                'Favourable',
                'Adverse',
                'Fill move',
                'After exit',
                'Exit',
                'Net',
              ].map((h) => (
                <th key={h}>{h}</th>
              ))}
            </tr>
          </thead>
          <tbody>
            {fills.toReversed().map((f) => (
              <tr key={f.id}>
                <td>
                  <Link to={tradePath(f.id)}>
                    #{f.id} · {when(f.opened)}
                  </Link>
                </td>
                <td>{f.venue}</td>
                <td>{f.side}</td>
                <td>{num(f.delay)}s</td>
                <td>{num(f.entryDrift)}</td>
                <td>{num(f.favorable)}</td>
                <td>{num(f.adverse)}</td>
                <td>{num(f.move)}</td>
                <td>{num(f.afterExit)}</td>
                <td>{words(f.reason)}</td>
                <td className={tone(f.net)}>{num(f.net)}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
    </>
  )
}
