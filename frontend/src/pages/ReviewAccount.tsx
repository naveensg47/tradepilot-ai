import { useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { fetchTrade, fetchTrades } from '../api/autopilotApi'
import type { Trade } from '../api/autopilotTypes'
import { fetchTradeNotes } from '../api/journalApi'
import { TRADE_NOTES_KEY } from '../lib/tradeNotes'
import { TradeNoteEditor } from '../components/TradeNoteEditor'
import { Thesis } from '../components/DecisionReview'
import { TradeDayChart } from '../components/TradeDayChart'
import { DateFilterBar } from '../components/DateFilterBar'
import { RealMoneyBadge } from '../components/RealMoneyBadge'
import { useDateFilter } from '../hooks/useDateFilter'

/** Every closed trade in full, one at a time; the date filter picks them by the day they ended. */
export function Journal() {
  const dates = useDateFilter()
  const limit = dates.active ? 200 : 100
  const q = useQuery({
    queryKey: ['autopilot', 'trades', 'journal', { limit, ...dates.range }],
    queryFn: () => fetchTrades(limit, dates.range),
    refetchInterval: 30000,
  })
  const [id, setId] = useState<number>()
  const bar = <DateFilterBar label="Trade dates" state={dates} />
  if (q.error || !q.data)
    return (
      <div className="space-y-3">
        {bar}
        <p>{q.error ? 'Trade history unavailable' : 'Loading trade history…'}</p>
      </div>
    )
  const closed = q.data.filter((t) => t.status === 'CLOSED')
  const trade = closed.find((t) => t.id === id) ?? closed[0]
  const index = closed.indexOf(trade)
  if (!trade)
    return (
      <div className="space-y-3">
        {bar}
        <p>
          {dates.active
            ? `No trades closed ${dates.phrase}.`
            : `No closed trades in the last ${limit} records.`}
        </p>
      </div>
    )
  return (
    <div className="space-y-3">
      {bar}
      <div className="desk journal-picker">
        <label>
          Closed trade ·{' '}
          {dates.active && q.data.length < limit ? dates.phrase : `last ${limit} records`}{' '}
          <select value={trade.id} onChange={(e) => setId(Number(e.target.value))}>
            {closed.map((t) => (
              <option key={t.id} value={t.id}>
                #{t.id} · {t.symbol} {t.direction} ·{' '}
                {t.closedAt && new Date(t.closedAt).toLocaleString()}
              </option>
            ))}
          </select>
        </label>
        <div className="workspace-actions">
          <button
            className="desk-link"
            disabled={index === 0}
            onClick={() => setId(closed[index - 1].id)}
          >
            Previous
          </button>
          <span aria-live="polite">
            {index + 1} / {closed.length}
          </span>
          <button
            className="desk-link"
            disabled={index === closed.length - 1}
            onClick={() => setId(closed[index + 1].id)}
          >
            Next
          </button>
        </div>
      </div>
      <ReviewTrade key={trade.id} trade={trade} />
    </div>
  )
}
function ReviewTrade({ trade: t }: { trade: Trade }) {
  const detail = useQuery({
    queryKey: ['autopilot', 'trade', t.id],
    queryFn: () => fetchTrade(t.id),
  })
  const notes = useQuery({
    queryKey: [...TRADE_NOTES_KEY, [t.id]],
    queryFn: () => fetchTradeNotes([t.id]),
  })
  return (
    <div className="grid gap-4 xl:grid-cols-[minmax(0,1fr)_22rem]">
      <section className="desk space-y-3">
        <h2>
          {t.symbol} · {t.direction} · {t.exitReason ?? 'Closed'} <RealMoneyBadge venue={t.venue} />
        </h2>
        <p>
          Entry {t.entryPrice ?? '—'} → Exit {t.exitPrice ?? '—'} · P&amp;L {t.pnl ?? '—'} · Fees{' '}
          {t.fees ?? '—'}
        </p>
        <TradeDayChart trade={t} />
        <h2>Execution timeline</h2>
        {detail.error || detail.data?.trade.id !== t.id ? (
          <p>{detail.isFetching ? 'Loading…' : 'Timeline unavailable'}</p>
        ) : (
          <ol>
            {detail.data.events.map((e, i) => (
              <li key={i} className="border-t border-slate-800 py-2">
                <time className="text-xs text-cyan-300">{new Date(e.at).toLocaleString()}</time> ·{' '}
                {e.type}
                <p>{e.detail}</p>
              </li>
            ))}
          </ol>
        )}
      </section>
      <div className="space-y-4">
        <section className="desk">
          <h2>Decision and risk</h2>
          <Thesis id={t.decisionId} />
          <p className="mt-3">
            Recorded risk {t.riskPct}% · Stop {t.stopPrice} · TP {t.takeProfitPrice}
          </p>
          <p className="text-xs text-slate-400">
            Historical settings version and execution mode unavailable in this record.
          </p>
        </section>
        <section className="desk">
          <h2>Post-trade assessment</h2>
          {notes.error || !notes.data ? (
            <p>{notes.error ? 'Notes unavailable' : 'Loading notes…'}</p>
          ) : (
            <TradeNoteEditor tradeId={t.id} note={notes.data.find((n) => n.tradeId === t.id)} />
          )}
        </section>
      </div>
    </div>
  )
}
