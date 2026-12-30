import { useMutation, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { Link } from 'react-router'
import { closeTrade } from '../api/autopilotApi'
import type { Trade } from '../api/autopilotTypes'
import { ApiError } from '../api/http'
import { useInstruments } from '../hooks/useInstruments'
import { useNow } from '../hooks/useNow'
import { useOpenOnClick } from '../hooks/useOpenOnClick'
import { useSharedLivePrices } from '../hooks/useSharedLivePrices'
import { assetName, formatUsd } from '../lib/decisions'
import { TONE_CLASS } from '../lib/discipline'
import { formatAge, formatPriceToTick } from '../lib/format'
import { formatSignedUsd, livePnl, moneyTone } from '../lib/money'
import { positionDistances, positionQuote } from '../lib/positionQuote'
import { signedPoints } from '../lib/scorecard'
import {
  canClose,
  contractsLine,
  currentStop,
  finalTarget,
  finalTargetName,
  hasOneTarget,
  planLine,
  stageLabel,
  TRADE_STATUS_LABELS,
  tradePath,
  tradeResult,
  tradeTone,
} from '../lib/trades'
import { AssetMark } from './AssetMark'
import { RealMoneyBadge } from './RealMoneyBadge'
import { SetupGradeBadge } from './SetupGradeBadge'
import { SideBadge } from './SideBadge'
import { StrategyLine } from './StrategyLine'
import { TradeLadder } from './TradeLadder'
import { TradeOpinionNote } from './TradeOpinionNote'
import { TradeSteps } from './TradeSteps'
import { TradeTypeBadge } from './TradeTypeBadge'

/** Colour of a trade's status pill; finished trades are grey. */
const STATUS_CLASS = {
  ...TONE_CLASS,
  done: 'bg-slate-500/20 text-slate-300 border-slate-500/40',
} as const

/** Colour of a result line. */
const RESULT_CLASS = { gain: 'text-emerald-300', loss: 'text-rose-300', neutral: 'text-slate-400' }

/**
 * One running trade: side, market, live result, status, plan and its history on demand. In the list
 * a click opens the trade's own page (ADR-0171); on that page the history is always shown.
 */
export function RunningTradeCard({
  trade,
  now,
  updated,
  alone = false,
}: {
  trade: Trade
  now: number
  /** When the trade was last read, in milliseconds; 0 when the last read failed. */
  updated: number
  /** On the trade's own page: nothing to open, and the page itself lists what happened. */
  alone?: boolean
}) {
  const [open, setOpen] = useState(false)
  const openOnClick = useOpenOnClick()
  const Box = alone ? 'section' : 'li'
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
  // take-profit order on Delta. A trade with one target shows just that one.
  const oneTarget = hasOneTarget(trade)
  const target1 = trade.plan?.target1 ?? trade.target1
  const target2 = trade.plan ? trade.plan.target2 : trade.target2
  const target3 = finalTarget(trade)
  const levels = [
    [trade.entryPrice ? 'Filled entry' : 'Planned entry', trade.entryPrice ?? trade.plannedEntry],
    ['Last', price == null ? null : String(price)],
    [currentStop(trade) !== trade.stopPrice ? 'SL now' : 'SL', currentStop(trade)],
    ...(!oneTarget && target1 && target1 !== target3 ? [['TP1', target1]] : []),
    ...(!oneTarget && target2 && target2 !== target3 && target2 !== target1
      ? [['TP2', target2]]
      : []),
    [`${finalTargetName(trade)} (take-profit)`, target3],
  ]
  const result = tradeResult(trade)
  const plan = planLine(trade, now)
  return (
    <Box
      className={`surface position-ticket text-sm ${alone ? '' : 'cursor-pointer hover:border-slate-600'}`}
      {...(alone ? {} : openOnClick(tradePath(trade.id)))}
    >
      {trade.status === 'UNCONFIRMED' && (
        <p className="mb-3 text-amber-200">
          Verify this order on the exchange before taking further action.
        </p>
      )}
      <div className="flex flex-wrap items-center gap-2">
        <AssetMark symbol={trade.symbol} />
        <SideBadge sell={trade.direction === 'SHORT'} />
        {alone ? (
          <span className="font-medium">
            {assetName(trade.symbol)} · {contractsLine(trade)}
          </span>
        ) : (
          <Link to={tradePath(trade.id)} className="font-medium hover:underline">
            {assetName(trade.symbol)} · {contractsLine(trade)}
          </Link>
        )}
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
            {stageLabel(trade, trade.plan)}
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
      <TradeOpinionNote
        decisionId={trade.decisionId}
        strategy={trade.strategy}
        brief={!alone}
        className="mt-2"
      />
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
        <Link className="text-sky-300 hover:underline" to={`/markets/${trade.symbol}`}>
          Live chart
        </Link>
        {!alone && (
          <button
            type="button"
            aria-expanded={open}
            onClick={() => setOpen(!open)}
            className="text-sky-300 hover:underline"
          >
            {open ? 'Hide what happened' : 'What happened'}
          </button>
        )}
        {canClose(trade) && (
          <div className="sm:ml-auto">
            <CloseButton trade={trade} />
          </div>
        )}
      </div>
      {open && <TradeSteps id={trade.id} now={now} />}
    </Box>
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
