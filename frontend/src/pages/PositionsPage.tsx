import { PageTabs } from '../components/PageTabs'
import { TRADES_TABS } from '../lib/areas'
import { WorkspaceTitle } from '../components/Workspace'
import { useQuery } from '@tanstack/react-query'
import { Fragment, useState } from 'react'
import { Link } from 'react-router'
import { fetchExchangeAccount, fetchTrades } from '../api/autopilotApi'
import { fetchTradeNotes } from '../api/journalApi'
import { TradeNoteEditor } from '../components/TradeNoteEditor'
import { TRADE_NOTES_KEY } from '../lib/tradeNotes'
import type { ExchangeAccount, ExchangePosition, Trade } from '../api/autopilotTypes'
import { SideBadge } from '../components/SideBadge'
import { DateFilterBar } from '../components/DateFilterBar'
import { useDateFilter } from '../hooks/useDateFilter'
import { useInstruments } from '../hooks/useInstruments'
import { OPENS_CLASS, useOpenOnClick } from '../hooks/useOpenOnClick'
import { useNow } from '../hooks/useNow'
import { assetName, formatUsd } from '../lib/decisions'
import { formatAge, formatPrice, formatPriceToTick } from '../lib/format'
import {
  closedPoints,
  closedSummary,
  formatSignedUsd,
  moneyTone,
  wonCount,
  wonShare,
} from '../lib/money'
import { pointsTone, signedPoints } from '../lib/scorecard'
import {
  EXIT_REASON_LABELS,
  finishedMoney,
  isRunning,
  newestFirst,
  ORDER_KIND_LABELS,
  TRADE_STATUS_LABELS,
  tradePath,
} from '../lib/trades'
import { whenText } from '../lib/dateFilter'
import { useAccountChoice } from '../hooks/useAccountChoice'
import { RESULT_LABELS } from '../lib/venue'
import { AccountPicker } from '../components/AccountPicker'
import { RunningTradeCard } from '../components/RunningTradeCard'
import { TradeSteps } from '../components/TradeSteps'
import { useLiveTrades } from '../hooks/useLiveTrades'
import { MultiDayCard } from '../components/MultiDayCard'
import { HourTradesCard } from '../components/HourTradesCard'
import { RangeTrialCard } from '../components/RangeTrialCard'
import { TradeTypeBadge } from '../components/TradeTypeBadge'
import { StrategyLine } from '../components/StrategyLine'
import { TradeLessonsCard } from '../components/TradeLessonsCard'
import { TradeOpinionNote } from '../components/TradeOpinionNote'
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
      <WorkspaceTitle title="Trades" area="Execution" />
      <PageTabs label="Trades" tabs={TRADES_TABS} />
      <TradesSection />
      <TradeLessonsCard />
      <MultiDayCard />
      <HourTradesCard />
      <RangeTrialCard />
      <OnDeltaSection />
    </div>
  )
}

/** Most finished trades listed: the newest ones, or with a date filter all the backend allows. */
const LATEST_TRADES = 50
const MOST_TRADES = 200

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
  const running = every.filter(isRunning)
  const finished = newestFirst(all.filter((t) => !isRunning(t)))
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
              <RunningTradeCard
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

/**
 * Finished trades as a table: when, market, side, entry, exit, points, result and how it ended. A
 * click on a row opens the trade (ADR-0171).
 */
function FinishedTable({ trades, now }: { trades: readonly Trade[]; now: number }) {
  const instruments = useInstruments()
  const openOnClick = useOpenOnClick()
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
                  <tr
                    className={`border-b border-slate-800/70 ${OPENS_CLASS}`}
                    {...openOnClick(tradePath(t.id))}
                  >
                    <td className="px-3 py-2 text-slate-400">
                      {whenText(t.closedAt ?? t.createdAt, now)}
                    </td>
                    <td className="px-3 py-2">
                      <span className="flex items-center gap-2">
                        <SideBadge sell={t.direction === 'SHORT'} />
                        <Link to={tradePath(t.id)} className="hover:underline">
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
                        <TradeOpinionNote
                          decisionId={t.decisionId}
                          strategy={t.strategy}
                          className="mt-2"
                        />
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
                  <td className="py-1">
                    <PositionName position={p} />
                  </td>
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

/**
 * The market of a position on Delta, linked to the trade behind it (ADR-0171). Delta adds trades on
 * one market together, so there is a link only when exactly one running trade fits.
 */
function PositionName({ position }: { position: ExchangePosition }) {
  const { trades } = useLiveTrades(position.symbol)
  const fitting = trades.filter((t) => t.status === 'OPEN' && t.direction === position.side)
  const name = assetName(position.symbol)
  return fitting.length === 1 ? (
    <Link to={tradePath(fitting[0].id)} className="text-sky-300 hover:underline">
      {name}
    </Link>
  ) : (
    name
  )
}
