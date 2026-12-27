import { AssetMark } from '../components/AssetMark'
import { WorkspaceTitle, DeskLink } from '../components/Workspace'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Fragment, useState } from 'react'
import { Link } from 'react-router'
import { closeTrade, fetchExchangeAccount, fetchTrade, fetchTrades } from '../api/autopilotApi'
import { fetchTradeNotes } from '../api/journalApi'
import { TradeNoteEditor } from '../components/TradeNoteEditor'
import { TRADE_NOTES_KEY } from '../lib/tradeNotes'
import type { ExchangeAccount, Trade } from '../api/autopilotTypes'
import { ApiError } from '../api/http'
import { SideBadge } from '../components/SideBadge'
import { DateFilterBar } from '../components/DateFilterBar'
import { useDateFilter } from '../hooks/useDateFilter'
import { useInstruments } from '../hooks/useInstruments'
import { useNow } from '../hooks/useNow'
import { useSharedLivePrices } from '../hooks/useSharedLivePrices'
import { assetName, formatUsd } from '../lib/decisions'
import { TONE_CLASS } from '../lib/discipline'
import { formatAge, formatPrice, formatPriceToTick } from '../lib/format'
import {
  closedPoints,
  closedSummary,
  formatSignedUsd,
  livePnl,
  moneyTone,
  wonCount,
  wonShare,
} from '../lib/money'
import { pointsTone, signedPoints } from '../lib/scorecard'
import {
  canClose,
  contractsLine,
  currentStop,
  EXIT_REASON_LABELS,
  finalTarget,
  finishedMoney,
  ORDER_KIND_LABELS,
  planLine,
  STAGE_LABELS,
  TRADE_STATUS_LABELS,
  stepText,
  tradeResult,
  tradeTone,
} from '../lib/trades'
import { whenText } from '../lib/dateFilter'
import { positionQuote, positionDistances } from '../lib/positionQuote'
import { useAccountChoice } from '../hooks/useAccountChoice'
import { RESULT_LABELS } from '../lib/venue'
import { AccountPicker } from '../components/AccountPicker'
import { RealMoneyBadge } from '../components/RealMoneyBadge'
import { MultiDayCard } from '../components/MultiDayCard'
import { RangeTrialCard } from '../components/RangeTrialCard'
import { SetupGradeBadge } from '../components/SetupGradeBadge'
import { TradeLadder } from '../components/TradeLadder'
import { TradeTypeBadge } from '../components/TradeTypeBadge'
import { StrategyLine } from '../components/StrategyLine'
import { TradeLessonsCard } from '../components/TradeLessonsCard'
import { TradeReviewNote } from '../components/TradeReviewNote'
import { useTradeReviews } from '../hooks/useTradeReviews'
import {
  resultsByType,
  TRADE_TYPE_HINTS,
  TRADE_TYPE_LABELS,
  TRADE_TYPES,
  tradesOfType,
  type TradeTypeFilter,
} from '../lib/tradeTypes'

/** Colour of a trade's status pill; finished trades are grey. */
const STATUS_CLASS = {
  ...TONE_CLASS,
  done: 'bg-slate-500/20 text-slate-300 border-slate-500/40',
} as const

/** Colour of a result line. */
const RESULT_CLASS = { gain: 'text-emerald-300', loss: 'text-rose-300', neutral: 'text-slate-400' }

/**
 * Trades (/positions, Phase 2c; laid out per ADR-0042): the trades the autopilot sent to Delta, each with its
 * plan and result after fees, and, read live from Delta, what is really there now (balance,
 * positions, orders with their stop-loss and take-profit legs). Delta is the source of truth, so
 * the two are shown side by side. Open trades show the trade manager's plan (ADR-0026) and a Close
 * button, which is always allowed because it only lowers risk; opening trades by hand arrives in
 * Phase 4.
 */
export function PositionsPage() {
  return (
    <div className="space-y-6">
      <WorkspaceTitle title="Trades" area="Execution">
        <DeskLink to="/review/risk">Risk center</DeskLink>
        <DeskLink to="/review/journal">Trade journal</DeskLink>
      </WorkspaceTitle>
      <TradesSection />
      <TradeLessonsCard />
      <MultiDayCard />
      <RangeTrialCard />
      <OnDeltaSection />
    </div>
  )
}

/** Most finished trades listed: the newest ones, or with a date filter all the backend allows. */
const LATEST_TRADES = 50
const MOST_TRADES = 200

/** Statuses that are still running: waiting for the entry, or open. */
const RUNNING: ReadonlySet<Trade['status']> = new Set([
  'WAITING_FOR_ENTRY',
  'OPEN',
  'PLACING',
  'UNCONFIRMED',
])

/**
 * The autopilot's real trades (ADR-0042 layout): totals of the finished ones, then the trades
 * running now with their live result, then the finished ones as a table, newest first. The date
 * filter (ADR-0117) picks finished trades by the day they ended; running trades always show, so a
 * filter can never hide an open position. Testnet and real money are shown one at a time (ADR-0153).
 */
function TradesSection() {
  const now = useNow(30_000)
  const [type, setType] = useState<TradeTypeFilter>('ALL')
  const dates = useDateFilter()
  const choice = useAccountChoice()
  const limit = dates.active ? MOST_TRADES : LATEST_TRADES
  const trades = useQuery({
    queryKey: ['autopilot', 'trades', { limit, ...dates.range, account: choice.account }],
    queryFn: () => fetchTrades(limit, dates.range, choice.account),
    enabled: choice.ready,
    refetchInterval: 10_000,
  })
  const every = trades.data ?? []
  // Scalp, intraday and swing trades apart (ADR-0114); "All" keeps the old view.
  const all = tradesOfType(every, type)
  const running = every.filter((t) => RUNNING.has(t.status))
  const finished = all.filter((t) => !RUNNING.has(t.status))
  return (
    <section aria-label="Trades by the autopilot" className="space-y-4">
      <div className="flex flex-wrap items-center gap-3">
        <AccountPicker choice={choice} />
        <DateFilterBar label="Trade dates" state={dates} />
        {every.length > 0 && <TradeTypeTabs trades={every} value={type} onChange={setType} />}
      </div>
      {trades.isPending && <p className="text-sm text-slate-400">Loading…</p>}
      {trades.error && <p className="text-rose-300">Could not load the trades.</p>}
      {dates.active && trades.isSuccess && (
        <p className="text-xs text-slate-400">
          {finished.length === 0
            ? `No trades finished ${dates.phrase}.`
            : `Trades that finished ${dates.phrase}, India time.`}
          {running.length > 0 && ' Trades still running are always shown.'}
          {every.length >= MOST_TRADES &&
            ` Only the newest ${MOST_TRADES} are listed, so the totals are partial: pick fewer days.`}
        </p>
      )}
      {!dates.active && trades.isSuccess && every.length === 0 && (
        <p className="text-sm text-slate-400">
          No {choice.account ? RESULT_LABELS[choice.account].toLowerCase() : 'exchange'} trades yet.{' '}
          <Link to="/autopilot/setup" className="text-sky-300 hover:underline">
            Review trading mode
          </Link>{' '}
          on the Autopilot page.
        </p>
      )}
      {!dates.active && every.length > 0 && type !== 'ALL' && all.length === 0 && (
        <p className="text-sm text-slate-400">
          No {TRADE_TYPE_LABELS[type].toLowerCase()} trades in the last {LATEST_TRADES} yet.{' '}
          {TRADE_TYPE_HINTS[type]}
        </p>
      )}
      {/* No totals while the account is unknown: they would add demo and real money together. */}
      {all.length > 0 && choice.account && (
        <Totals
          trades={all}
          running={running.length}
          period={dates.active ? dates.phrase : `newest ${LATEST_TRADES}`}
        />
      )}
      {every.length > 0 && choice.account && type === 'ALL' && (
        <ByTradeType trades={every} onPick={setType} />
      )}
      {type !== 'ALL' && running.length > 0 && (
        <p className="text-xs text-amber-200">
          Running orders and positions remain visible across all trade types. The filter applies to
          results and history.
        </p>
      )}
      {running.length > 0 && (
        <div className="space-y-2">
          <h2 className="text-lg font-semibold">Running now</h2>
          <ul className="space-y-2">
            {running.map((t) => (
              <TradeRow
                key={t.id}
                trade={t}
                now={now}
                updated={trades.isError ? 0 : trades.dataUpdatedAt}
              />
            ))}
          </ul>
        </div>
      )}
      {finished.length > 0 && <FinishedTable trades={finished} now={now} />}
    </section>
  )
}

/** Tabs above the trades: All, Scalp, Intraday, Swing, each with how many trades it holds. */
function TradeTypeTabs({
  trades,
  value,
  onChange,
}: {
  trades: readonly Trade[]
  value: TradeTypeFilter
  onChange: (next: TradeTypeFilter) => void
}) {
  const tabs: { key: TradeTypeFilter; label: string; hint: string }[] = [
    { key: 'ALL', label: 'All', hint: 'Every trade' },
    ...TRADE_TYPES.map((t) => ({ key: t, label: TRADE_TYPE_LABELS[t], hint: TRADE_TYPE_HINTS[t] })),
  ]
  return (
    <div
      role="tablist"
      aria-label="Trade type"
      className="flex flex-wrap gap-1 rounded-lg bg-slate-950/60 p-1 text-sm ring-1 ring-slate-800"
    >
      {tabs.map((tab) => {
        const count = tradesOfType(trades, tab.key).length
        const selected = value === tab.key
        return (
          <button
            key={tab.key}
            type="button"
            role="tab"
            aria-selected={selected}
            title={tab.hint}
            onClick={() => onChange(tab.key)}
            className={`rounded-md px-3 py-1 ${
              selected ? 'bg-sky-500/20 text-sky-100' : 'text-slate-400 hover:text-slate-200'
            }`}
          >
            {tab.label} <span className="tabular-nums opacity-70">{count}</span>
          </button>
        )
      })}
    </div>
  )
}

/** One small card per trade type: closed result after fees, won and lost, how many running. */
function ByTradeType({
  trades,
  onPick,
}: {
  trades: readonly Trade[]
  onPick: (type: TradeTypeFilter) => void
}) {
  return (
    <section aria-label="Results by trade type" className="grid gap-2 sm:grid-cols-3">
      {resultsByType(trades).map(({ type, total, summary }) => (
        <button
          key={type}
          type="button"
          onClick={() => onPick(type)}
          title={TRADE_TYPE_HINTS[type]}
          className="surface p-3 text-left hover:border-slate-600"
        >
          <span className="flex items-center justify-between gap-2">
            <TradeTypeBadge type={type} />
            <span className="text-xs text-slate-500">
              {total} trade{total === 1 ? '' : 's'}
            </span>
          </span>
          <span
            className={`mt-2 block text-xl font-semibold tabular-nums ${moneyTone(summary.net)}`}
          >
            {summary.count > 0 ? formatSignedUsd(summary.net) : '–'}
          </span>
          <span className="block text-xs text-slate-400">
            {summary.count > 0
              ? `${wonShare(summary)} won · ${wonCount(summary)}`
              : 'no closed trades yet'}
          </span>
        </button>
      ))}
    </section>
  )
}

/** Big numbers for the trades on this page: result after fees, how many won, fees, running. */
function Totals({
  trades,
  running,
  period,
}: {
  trades: readonly Trade[]
  running: number
  /** Which trades these are, for example "in the last 7 days". */
  period: string
}) {
  const s = closedSummary(trades)
  const tiles = [
    {
      label: `Result of ${s.count} closed trade${s.count === 1 ? '' : 's'}`,
      value: formatSignedUsd(s.net),
      tone: moneyTone(s.net),
      hint: `after fees, ${period}`,
    },
    { label: 'Trades won', value: wonShare(s), tone: '', hint: `${wonCount(s)}, ${period}` },
    { label: 'Fees paid', value: formatUsd(s.fees), tone: '', hint: 'to Delta' },
    {
      label: 'Running now',
      value: String(running),
      tone: '',
      hint: 'all types, including pending orders',
    },
  ]
  return (
    <dl className="surface metric-strip grid grid-cols-2 lg:grid-cols-4">
      {tiles.map((t) => (
        <div key={t.label} className="metric">
          <dt className="text-xs text-slate-400">{t.label}</dt>
          <dd className={`mt-1 text-2xl font-semibold tabular-nums ${t.tone}`}>{t.value}</dd>
          <dd className="text-xs text-slate-500">{t.hint}</dd>
        </div>
      ))}
    </dl>
  )
}

/** Finished trades as a table: when, market, side, entry, exit, points, result and how it ended. */
function FinishedTable({ trades, now }: { trades: readonly Trade[]; now: number }) {
  const instruments = useInstruments()
  const [open, setOpen] = useState<number | null>(null)
  const [filter, setFilter] = useState('')
  const query = filter.trim().toLowerCase()
  const visible = trades.filter((t) =>
    [
      t.symbol,
      assetName(t.symbol),
      '#' + t.id,
      t.direction,
      TRADE_STATUS_LABELS[t.status],
      t.tradeType ? TRADE_TYPE_LABELS[t.tradeType] : '',
      t.strategy?.name ?? '',
    ]
      .join(' ')
      .toLowerCase()
      .includes(query),
  )
  const ids = trades.map((t) => t.id)
  const notes = useQuery({
    queryKey: [...TRADE_NOTES_KEY, ids],
    queryFn: () => fetchTradeNotes(ids),
  })
  const reviews = useTradeReviews()
  const reviewFor = (id: number) => reviews.data?.reviews.find((r) => r.tradeId === id)
  const noteFor = (id: number) => notes.data?.find((n) => n.tradeId === id)
  return (
    <div className="space-y-2">
      <div className="workspace-title">
        <h2 className="text-lg font-semibold">Finished</h2>
        <input
          type="search"
          className="desk-search"
          aria-label="Search finished trades"
          placeholder="Market, strategy, direction or ID"
          value={filter}
          onChange={(e) => setFilter(e.target.value)}
        />
      </div>
      {query && (
        <p role="status">
          {visible.length} of {trades.length} finished trades
        </p>
      )}
      <div className="overflow-x-auto surface">
        <table className="w-full text-sm whitespace-nowrap tabular-nums">
          <thead className="text-left text-xs text-slate-400">
            <tr className="border-b border-slate-800">
              <th className="px-3 py-2 font-normal">When</th>
              <th className="px-3 py-2 font-normal">Market</th>
              <th className="px-3 py-2 font-normal">Strategy</th>
              <th className="px-3 py-2 text-right font-normal">Entry</th>
              <th className="px-3 py-2 text-right font-normal">Exit</th>
              <th className="px-3 py-2 text-right font-normal">Points</th>
              <th className="px-3 py-2 text-right font-normal">Result</th>
              <th className="px-3 py-2 font-normal">How it ended</th>
              <th className="px-3 py-2" />
            </tr>
          </thead>
          <tbody>
            {visible.map((t) => {
              const tick = instruments[t.symbol]?.tickSize
              const points = closedPoints(t)
              const money = finishedMoney(t)
              const pnl = money.value
              const review = reviewFor(t.id)
              return (
                <Fragment key={t.id}>
                  <tr className="border-b border-slate-800/70">
                    <td className="px-3 py-2 text-slate-400">
                      {whenText(t.closedAt ?? t.createdAt, now)}
                    </td>
                    <td className="px-3 py-2">
                      <span className="flex items-center gap-2">
                        <SideBadge sell={t.direction === 'SHORT'} />
                        <Link to={`/insights/${t.decisionId}`} className="hover:underline">
                          {assetName(t.symbol)}
                        </Link>
                        <TradeTypeBadge type={t.tradeType} inferred={t.tradeTypeInferred} />
                        {noteFor(t.id) && (
                          <span title={noteFor(t.id)?.note} aria-label="Has a note">
                            📝
                          </span>
                        )}
                      </span>
                    </td>
                    <td className="px-3 py-2 text-slate-300" title={t.strategy?.meaning}>
                      {t.strategy?.name ?? '–'}
                    </td>
                    <td className="px-3 py-2 text-right">
                      {formatPriceToTick(t.entryPrice ?? t.plannedEntry, tick)}
                    </td>
                    <td className="px-3 py-2 text-right">{formatPriceToTick(t.exitPrice, tick)}</td>
                    <td className={`px-3 py-2 text-right ${pointsTone(points)}`}>
                      {points === null ? '–' : signedPoints(points)}
                    </td>
                    <td className={`px-3 py-2 text-right font-semibold ${moneyTone(pnl)}`}>
                      {pnl === null ? (
                        <span className="font-normal text-slate-400">{money.text}</span>
                      ) : (
                        formatSignedUsd(pnl)
                      )}
                    </td>
                    <td className="px-3 py-2 text-slate-300 normal-nums">
                      {t.exitReason
                        ? EXIT_REASON_LABELS[t.exitReason]
                        : TRADE_STATUS_LABELS[t.status]}
                    </td>
                    <td className="px-3 py-2 text-right">
                      <button
                        type="button"
                        aria-expanded={open === t.id}
                        onClick={() => setOpen(open === t.id ? null : t.id)}
                        className="text-xs text-sky-300 hover:underline"
                      >
                        {open === t.id ? 'Hide' : 'Why, review & note'}
                      </button>
                    </td>
                  </tr>
                  {open === t.id && (
                    <tr className="border-b border-slate-800/70">
                      <td colSpan={9} className="px-3 pb-3 whitespace-normal">
                        <StrategyLine strategy={t.strategy} reason explain className="mt-2" />
                        {review && (
                          <div className="mt-3 rounded-lg bg-slate-950/60 p-3">
                            <h3 className="mb-2 text-sm font-medium">What the autopilot learned</h3>
                            <TradeReviewNote review={review} />
                          </div>
                        )}
                        <TradeNoteEditor tradeId={t.id} note={noteFor(t.id)} />
                        <TradeSteps id={t.id} now={now} />
                      </td>
                    </tr>
                  )}
                </Fragment>
              )
            })}
          </tbody>
        </table>
      </div>
    </div>
  )
}

/** One running trade: side, market, live result, status, plan and its history on demand. */
function TradeRow({ trade, now, updated }: { trade: Trade; now: number; updated: number }) {
  const [open, setOpen] = useState(false)
  const live = useSharedLivePrices()
  const instruments = useInstruments()
  const tick = instruments[trade.symbol]?.tickSize
  const sampledAt = useNow()
  const price =
    trade.status === 'OPEN' ? positionQuote(live, trade.symbol, sampledAt, trade.openedAt) : null
  const recent = updated > 0 && sampledAt - updated >= -1000 && sampledAt - updated <= 20000
  const distance =
    recent && trade.plan?.stage !== 'EXITING'
      ? positionDistances(
          trade.direction,
          Number(currentStop(trade)),
          Number(finalTarget(trade)),
          price,
        )
      : null
  const pnl = livePnl(trade, recent ? price : null, instruments[trade.symbol]?.contractValue)
  // TP1 and TP2 from the trade manager once filled, from the plan before (ADR-0114); TP3 is the
  // take-profit order on Delta.
  const target1 = trade.plan?.target1 ?? trade.target1
  const target2 = trade.plan ? trade.plan.target2 : trade.target2
  const target3 = finalTarget(trade)
  const levels = [
    [trade.entryPrice ? 'Filled entry' : 'Planned entry', trade.entryPrice ?? trade.plannedEntry],
    ['Last', price == null ? null : String(price)],
    [currentStop(trade) !== trade.stopPrice ? 'SL now' : 'SL', currentStop(trade)],
    ...(target1 && target1 !== target3 ? [['TP1', target1]] : []),
    ...(target2 && target2 !== target3 && target2 !== target1 ? [['TP2', target2]] : []),
    ['TP3 (take-profit)', target3],
  ]
  const result = tradeResult(trade)
  const plan = planLine(trade, now)
  return (
    <li className="surface position-ticket text-sm">
      {trade.status === 'UNCONFIRMED' && (
        <p className="mb-3 text-amber-200">
          Verify this order on the exchange before taking further action.
        </p>
      )}
      <div className="flex flex-wrap items-center gap-2">
        <AssetMark symbol={trade.symbol} />
        <SideBadge sell={trade.direction === 'SHORT'} />
        <Link to={`/markets/${trade.symbol}`} className="font-medium hover:underline">
          {assetName(trade.symbol)} · {contractsLine(trade)}
        </Link>
        <span
          className={`rounded-full border px-2 py-0.5 text-xs font-semibold ${STATUS_CLASS[tradeTone(trade.status)]}`}
        >
          {TRADE_STATUS_LABELS[trade.status]}
        </span>
        <TradeTypeBadge type={trade.tradeType} inferred={trade.tradeTypeInferred} />
        <SetupGradeBadge grade={trade.setupGrade} riskPct={trade.riskPct} />
        <RealMoneyBadge venue={trade.venue} />
        {trade.status === 'OPEN' && trade.plan && (
          <span className="rounded-full border border-sky-500/40 bg-sky-500/10 px-2 py-0.5 text-xs text-sky-200">
            {STAGE_LABELS[trade.plan.stage]}
          </span>
        )}
        <span className="ml-auto flex items-center gap-3">
          {pnl && (
            <span
              className={`text-base font-semibold tabular-nums ${moneyTone(pnl.usd ?? pnl.points)}`}
            >
              {pnl.usd != null && formatSignedUsd(pnl.usd)} ({signedPoints(pnl.points)})
            </span>
          )}
          <span className="text-xs text-slate-500">{formatAge(trade.createdAt, now)}</span>
        </span>
      </div>
      <dl className="my-3 grid grid-cols-2 gap-px overflow-hidden rounded-lg bg-slate-800 sm:grid-cols-3 lg:grid-cols-6">
        {levels.map(([label, value]) => (
          <div key={label} className="bg-slate-950 px-3 py-2">
            <dt className="text-xs text-slate-400">{label}</dt>
            <dd className="break-all font-mono tabular-nums">
              {value == null ? '—' : formatPriceToTick(value, tick)}
            </dd>
          </div>
        ))}
      </dl>
      {!recent && (
        <p className="text-xs text-amber-300">
          Trade update overdue · verify the position and levels on Delta
        </p>
      )}
      {distance &&
        (distance.toStop <= 0 || distance.toTarget <= 0 ? (
          <p className="text-xs text-amber-300">
            Last price at or beyond {distance.toStop <= 0 ? 'stop' : 'take-profit'} · verify order
            status on Delta
          </p>
        ) : (
          <div className="mt-3 text-xs tabular-nums">
            <TradeLadder trade={trade} last={price} labels />
            <div
              className="flex flex-wrap justify-between gap-2"
              title="Measured from the last price to the recorded levels; Delta may trigger slightly apart"
            >
              <span className="text-rose-200">
                Stop · {Number(distance.toStop.toPrecision(6))} pts away
              </span>
              <span className="text-emerald-200">
                Last target · {Number(distance.toTarget.toPrecision(6))} pts away
              </span>
            </div>
          </div>
        ))}

      {trade.status === 'OPEN' && price == null && (
        <p className="text-xs text-amber-300">
          Fresh last price unavailable · estimated P&amp;L hidden
        </p>
      )}
      {plan ? (
        <p className="mt-3 text-slate-200 normal-nums">{plan}</p>
      ) : (
        <p className={`mt-3 ${RESULT_CLASS[result.tone]}`}>{result.text}</p>
      )}
      <StrategyLine strategy={trade.strategy} reason className="mt-3" />
      <div className="mt-3 flex flex-wrap items-center gap-x-4 gap-y-2 border-t border-slate-800 pt-3 text-xs text-slate-400">
        {trade.riskAmount && (
          <span>Initial risk before fees {formatUsd(Number(trade.riskAmount))}</span>
        )}
        {trade.plan?.target1HitAt && (
          <span>TP1 reached {formatAge(trade.plan.target1HitAt, now)}</span>
        )}
        {trade.plan?.target2HitAt && (
          <span>TP2 reached {formatAge(trade.plan.target2HitAt, now)}</span>
        )}
        <Link className="text-sky-300 hover:underline" to={`/insights/${trade.decisionId}`}>
          Review decision
        </Link>
        <button
          type="button"
          aria-expanded={open}
          onClick={() => setOpen(!open)}
          className="text-sky-300 hover:underline"
        >
          {open ? 'Hide what happened' : 'What happened'}
        </button>
        {canClose(trade) && (
          <div className="sm:ml-auto">
            <CloseButton trade={trade} />
          </div>
        )}
      </div>
      {open && <TradeSteps id={trade.id} now={now} />}
    </li>
  )
}

/**
 * Close by hand, with one confirming click: an open trade closes at market, a waiting entry is
 * cancelled. The list refreshes; the trade shows Closed once Delta confirms.
 */
function CloseButton({ trade }: { trade: Trade }) {
  const [confirming, setConfirming] = useState(false)
  const queryClient = useQueryClient()
  const close = useMutation({
    mutationFn: () => closeTrade(trade.id),
    onSuccess: () => {
      setConfirming(false)
      void queryClient.invalidateQueries({ queryKey: ['autopilot'] })
    },
  })
  const waiting = trade.status === 'WAITING_FOR_ENTRY'
  const question = waiting
    ? 'Cancel the entry order on Delta?'
    : 'Close the rest of this trade at the market price now?'
  const error =
    close.error instanceof ApiError && close.error.detail
      ? close.error.detail
      : close.error
        ? 'Could not close the trade. The stop-loss on Delta still protects it.'
        : null
  return (
    <div className="flex flex-wrap items-center gap-2 text-xs">
      {!confirming ? (
        <button
          type="button"
          onClick={() => setConfirming(true)}
          className="rounded-lg border border-rose-500/40 px-3 py-1.5 font-medium text-rose-200 hover:bg-rose-500/10"
        >
          {waiting ? 'Cancel entry' : 'Close trade'}
        </button>
      ) : (
        <>
          <span className="text-slate-300">{question}</span>
          <button
            type="button"
            disabled={close.isPending}
            onClick={() => close.mutate()}
            className="rounded bg-rose-600 px-2 py-1 font-semibold text-white hover:bg-rose-500 disabled:opacity-50"
          >
            {close.isPending ? 'Sending…' : waiting ? 'Yes, cancel' : 'Yes, close'}
          </button>
          <button
            type="button"
            onClick={() => setConfirming(false)}
            className="rounded border border-slate-600 px-2 py-1 text-slate-300 hover:bg-slate-800"
          >
            Keep it
          </button>
        </>
      )}
      {close.data && <span className="text-emerald-300">{close.data.message}</span>}
      {error && <span className="text-rose-300">{error}</span>}
    </div>
  )
}

/** A trade's audit log. */
function TradeSteps({ id, now }: { id: number; now: number }) {
  const detail = useQuery({ queryKey: ['autopilot', 'trade', id], queryFn: () => fetchTrade(id) })
  if (!detail.data) {
    return <p className="mt-2 text-xs text-slate-500">Loading…</p>
  }
  return (
    <ol className="mt-2 space-y-1 border-l border-slate-700 pl-3 text-xs">
      {detail.data.events.map((e) => (
        <li key={`${e.type}-${e.at}`} className="flex gap-3">
          <span className="w-16 shrink-0 text-slate-500">{formatAge(e.at, now)}</span>
          <span className="text-slate-300">{stepText(e.type, e.detail)}</span>
        </li>
      ))}
    </ol>
  )
}

/** What Delta shows right now. */
function OnDeltaSection() {
  const now = useNow(10_000)
  const account = useQuery({
    queryKey: ['autopilot', 'exchange'],
    queryFn: fetchExchangeAccount,
    refetchInterval: 15_000,
  })
  return (
    <section aria-label="On Delta right now" className="space-y-3">
      <h2 className="text-lg font-semibold">
        On Delta right now
        {account.data && (
          <span className="ml-2 text-sm font-normal text-slate-400">
            checked {formatAge(account.data.fetchedAt, now)}
          </span>
        )}
      </h2>
      {account.error && <p className="text-rose-300">Could not load the exchange view.</p>}
      {account.data && <DeltaView account={account.data} />}
    </section>
  )
}

/** Balance, positions and orders from Delta. */
function DeltaView({ account }: { account: ExchangeAccount }) {
  if (account.error) {
    return <p className="text-sm text-amber-200">{account.error}</p>
  }
  return (
    <div className="space-y-3 surface p-4 text-sm">
      <p className="text-slate-300">
        Balance:{' '}
        <span className="font-medium text-slate-100">
          {account.balance ? formatUsd(Number(account.balance)) : '—'}
        </span>{' '}
        {account.testnet && <span className="text-xs text-sky-300">(test money)</span>}
      </p>
      <div className="overflow-x-auto">
        <h3 className="mb-1 font-medium text-slate-200">Positions</h3>
        {account.positions.length === 0 ? (
          <p className="text-slate-400">No open positions.</p>
        ) : (
          <table className="w-full text-left whitespace-nowrap [&_td]:pr-4 [&_th]:pr-4">
            <thead className="text-xs text-slate-500">
              <tr>
                <th className="py-1">Asset</th>
                <th>Side</th>
                <th>Contracts</th>
                <th>Entry</th>
              </tr>
            </thead>
            <tbody>
              {account.positions.map((p) => (
                <tr key={p.symbol} className="border-t border-slate-800">
                  <td className="py-1">{assetName(p.symbol)}</td>
                  <td>
                    <SideBadge sell={p.side === 'SHORT'} />
                  </td>
                  <td>{p.contracts}</td>
                  <td>{formatPrice(p.entryPrice)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        )}
      </div>
      <div className="overflow-x-auto">
        <h3 className="mb-1 font-medium text-slate-200">Orders waiting</h3>
        {account.orders.length === 0 ? (
          <p className="text-slate-400">No open orders.</p>
        ) : (
          <table className="w-full text-left whitespace-nowrap [&_td]:pr-4 [&_th]:pr-4">
            <thead className="text-xs text-slate-500">
              <tr>
                <th className="py-1">Asset</th>
                <th>Kind</th>
                <th>Side</th>
                <th>Contracts</th>
                <th>Price</th>
                <th>Placed by</th>
              </tr>
            </thead>
            <tbody>
              {account.orders.map((o) => (
                <tr key={o.id} className="border-t border-slate-800">
                  <td className="py-1">{assetName(o.symbol)}</td>
                  <td>{ORDER_KIND_LABELS[o.kind]}</td>
                  <td>{o.side === 'BUY' ? 'Buy' : 'Sell'}</td>
                  <td>{o.contracts}</td>
                  <td>{o.price ? formatPrice(o.price) : 'at trigger'}</td>
                  <td>
                    {o.fromApp || o.kind !== 'ENTRY' ? 'TradePilot / bracket' : 'You on Delta'}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        )}
      </div>
    </div>
  )
}
