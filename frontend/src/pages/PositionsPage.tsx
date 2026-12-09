import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { Link } from 'react-router'
import { closeTrade, fetchExchangeAccount, fetchTrade, fetchTrades } from '../api/autopilotApi'
import type { ExchangeAccount, Trade } from '../api/autopilotTypes'
import { ApiError } from '../api/http'
import { useNow } from '../hooks/useNow'
import { assetName, formatUsd } from '../lib/decisions'
import { TONE_CLASS } from '../lib/discipline'
import { formatAge, formatPrice } from '../lib/format'
import {
  canClose,
  currentStop,
  ORDER_KIND_LABELS,
  planLine,
  runningCount,
  STAGE_LABELS,
  TRADE_STATUS_LABELS,
  stepText,
  tradeHeadline,
  tradeResult,
  tradeTone,
} from '../lib/trades'

/** Colour of a trade's status pill; finished trades are grey. */
const STATUS_CLASS = {
  ...TONE_CLASS,
  done: 'bg-slate-500/20 text-slate-300 border-slate-500/40',
} as const

/** Colour of a result line. */
const RESULT_CLASS = { gain: 'text-emerald-300', loss: 'text-rose-300', neutral: 'text-slate-400' }

/**
 * Positions & Orders (/positions, Phase 2c): the trades the autopilot sent to Delta, each with its
 * plan and result after fees, and, read live from Delta, what is really there now (balance,
 * positions, orders with their stop-loss and take-profit legs). Delta is the source of truth, so
 * the two are shown side by side. Open trades show the trade manager's plan (ADR-0026) and a Close
 * button, which is always allowed because it only lowers risk; opening trades by hand arrives in
 * Phase 4.
 */
export function PositionsPage() {
  return (
    <div className="space-y-6">
      <h1 className="text-2xl font-bold">Positions &amp; Orders</h1>
      <TradesSection />
      <OnDeltaSection />
    </div>
  )
}

/** The autopilot's real trades. */
function TradesSection() {
  const now = useNow(30_000)
  const trades = useQuery({
    queryKey: ['autopilot', 'trades'],
    queryFn: () => fetchTrades(50),
    refetchInterval: 10_000,
  })
  const running = trades.data ? runningCount(trades.data) : 0
  return (
    <section aria-label="Trades by the autopilot" className="space-y-2">
      <h2 className="text-lg font-semibold">
        Trades by the autopilot
        {running > 0 && <span className="ml-2 text-sm text-slate-400">{running} running</span>}
      </h2>
      {trades.error && <p className="text-rose-300">Could not load the trades.</p>}
      {trades.isSuccess && trades.data.length === 0 && (
        <p className="text-sm text-slate-400">
          No real trades yet. Choose{' '}
          <Link to="/autopilot" className="text-sky-300 hover:underline">
            Delta testnet
          </Link>{' '}
          on the Autopilot page and allowed trades will appear here.
        </p>
      )}
      <ul className="space-y-2">
        {trades.data?.map((t) => (
          <TradeRow key={t.id} trade={t} now={now} />
        ))}
      </ul>
    </section>
  )
}

/** One trade: headline, status, plan, result, and its history on demand. */
function TradeRow({ trade, now }: { trade: Trade; now: number }) {
  const [open, setOpen] = useState(false)
  const result = tradeResult(trade)
  const plan = planLine(trade, now)
  return (
    <li className="rounded-lg border border-slate-800 bg-slate-900/60 p-3 text-sm">
      <div className="flex flex-wrap items-center gap-2">
        <Link to={`/insights/${trade.decisionId}`} className="font-medium hover:underline">
          {tradeHeadline(trade)}
        </Link>
        <span
          className={`rounded-full border px-2 py-0.5 text-xs font-semibold ${STATUS_CLASS[tradeTone(trade.status)]}`}
        >
          {TRADE_STATUS_LABELS[trade.status]}
        </span>
        {trade.status === 'OPEN' && trade.plan && (
          <span className="rounded-full border border-sky-500/40 bg-sky-500/10 px-2 py-0.5 text-xs text-sky-200">
            {STAGE_LABELS[trade.plan.stage]}
          </span>
        )}
        <span className="ml-auto text-xs text-slate-500">{formatAge(trade.createdAt, now)}</span>
      </div>
      <p className="mt-1 text-slate-300">
        Entry {formatPrice(trade.entryPrice ?? trade.plannedEntry)} ·{' '}
        {currentStop(trade) !== trade.stopPrice ? 'Stop-loss now' : 'Stop-loss'}{' '}
        {formatPrice(currentStop(trade))} · Take-profit {formatPrice(trade.takeProfitPrice)}
        {trade.riskAmount && ` · Risk ${formatUsd(Number(trade.riskAmount))}`}
      </p>
      {plan ? (
        <p className="mt-1 text-slate-300">{plan}</p>
      ) : (
        <p className={`mt-1 ${RESULT_CLASS[result.tone]}`}>{result.text}</p>
      )}
      {canClose(trade) && <CloseButton trade={trade} />}
      <button
        type="button"
        aria-expanded={open}
        onClick={() => setOpen(!open)}
        className="mt-1 text-xs text-sky-300 hover:underline"
      >
        {open ? 'Hide what happened' : 'What happened'}
      </button>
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
    <div className="mt-2 flex flex-wrap items-center gap-2 text-xs">
      {!confirming ? (
        <button
          type="button"
          onClick={() => setConfirming(true)}
          className="rounded border border-rose-500/50 px-2 py-1 text-rose-200 hover:bg-rose-500/10"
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
    <div className="space-y-3 text-sm">
      <p className="text-slate-300">
        Balance:{' '}
        <span className="font-medium text-slate-100">
          {account.balance ? formatUsd(Number(account.balance)) : '—'}
        </span>{' '}
        {account.testnet && <span className="text-xs text-sky-300">(test money)</span>}
      </p>
      <div>
        <h3 className="mb-1 font-medium text-slate-200">Positions</h3>
        {account.positions.length === 0 ? (
          <p className="text-slate-400">No open positions.</p>
        ) : (
          <table className="w-full text-left">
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
                  <td>{p.side === 'LONG' ? 'Bought' : 'Sold'}</td>
                  <td>{p.contracts}</td>
                  <td>{formatPrice(p.entryPrice)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        )}
      </div>
      <div>
        <h3 className="mb-1 font-medium text-slate-200">Orders waiting</h3>
        {account.orders.length === 0 ? (
          <p className="text-slate-400">No open orders.</p>
        ) : (
          <table className="w-full text-left">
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
