import { useQuery } from '@tanstack/react-query'
import { useMemo } from 'react'
import { Link, useParams } from 'react-router'
import { fetchTrade } from '../api/autopilotApi'
import type { Trade } from '../api/autopilotTypes'
import { ApiError } from '../api/http'
import { fetchTradeNotes } from '../api/journalApi'
import { fetchTradeFilm } from '../api/tradeFilmApi'
import { CandleChart } from '../components/CandleChart'
import { RealMoneyBadge } from '../components/RealMoneyBadge'
import { RunningTradeCard } from '../components/RunningTradeCard'
import { SetupGradeBadge } from '../components/SetupGradeBadge'
import { SideBadge } from '../components/SideBadge'
import { StrategyLine } from '../components/StrategyLine'
import { TimeframeTabs } from '../components/TimeframeTabs'
import { TradeFilmPlayer } from '../components/TradeFilmPlayer'
import { TradeOpinionNote } from '../components/TradeOpinionNote'
import { TradeNoteEditor } from '../components/TradeNoteEditor'
import { TradeReviewNote } from '../components/TradeReviewNote'
import { TradeSteps } from '../components/TradeSteps'
import { TradeTypeBadge } from '../components/TradeTypeBadge'
import { WorkspaceTitle } from '../components/Workspace'
import { useChartBars } from '../hooks/useChartBars'
import { useChartTimeframe } from '../hooks/useChartTimeframe'
import { useInstruments } from '../hooks/useInstruments'
import { useNow } from '../hooks/useNow'
import { useSharedLivePrices } from '../hooks/useSharedLivePrices'
import { useTradeReviews } from '../hooks/useTradeReviews'
import { whenText } from '../lib/dateFilter'
import { assetName, formatUsd } from '../lib/decisions'
import { formatPriceToTick } from '../lib/format'
import { liveTradesLevels, liveTradeZone } from '../lib/liveTrade'
import { closedPoints, formatSignedUsd, moneyTone } from '../lib/money'
import { pointsTone, signedPoints } from '../lib/scorecard'
import { TRADE_NOTES_KEY } from '../lib/tradeNotes'
import { filmedTrade } from '../lib/tradeFilm'
import { contractsLine, finishedMoney, isRunning, tradeResult } from '../lib/trades'

/** A running trade is read again this often, as on the charts. */
const RUNNING_POLL_MS = 5_000

/**
 * One trade on its own page (/positions/:tradeId, ADR-0171). Every trade shown in the app links here.
 * It is read by its number, so it opens whatever account, dates or trade type the Trades page is
 * set to, and however old the trade is.
 */
export function TradePage() {
  const { tradeId } = useParams()
  const id = Number(tradeId)
  const valid = Number.isSafeInteger(id) && id > 0
  const now = useNow(30_000)
  const query = useQuery({
    queryKey: ['autopilot', 'trade', id],
    queryFn: () => fetchTrade(id),
    enabled: valid,
    // "No such trade" is an answer; asking again changes nothing.
    retry: (count, error) => !isMissing(error) && count < 2,
    refetchInterval: (q) =>
      q.state.data && isRunning(q.state.data.trade) ? RUNNING_POLL_MS : false,
  })
  const trade = query.data?.trade
  const missing = !valid || isMissing(query.error)
  return (
    <div className="space-y-6">
      <WorkspaceTitle
        title={trade ? `${assetName(trade.symbol)} trade #${trade.id}` : 'Trade'}
        area="Trades"
      >
        <Link to="/positions" className="desk-link">
          All trades
        </Link>
      </WorkspaceTitle>
      {missing && <p className="text-slate-300">There is no trade with this number.</p>}
      {!missing && query.isPending && <p className="text-sm text-slate-400">Loading…</p>}
      {!missing && query.isError && (
        <p role="alert" className="text-rose-300">
          {trade ? 'Could not refresh this trade.' : 'Could not load this trade.'}
        </p>
      )}
      {trade && !missing && (
        <>
          {isRunning(trade) ? (
            <>
              <RunningTradeCard
                trade={trade}
                now={now}
                updated={query.isError ? 0 : query.dataUpdatedAt}
                alone
              />
              <LiveChart trade={trade} />
            </>
          ) : (
            <FinishedTrade trade={trade} now={now} />
          )}
          {/* A finished trade that opened shows its steps in the film. */}
          {(isRunning(trade) || !trade.openedAt) && <Steps id={trade.id} now={now} />}
          <TradeNote id={trade.id} />
        </>
      )}
    </div>
  )
}

/** True when the server answered that the trade does not exist, or belongs to someone else. */
function isMissing(error: Error | null): boolean {
  return error instanceof ApiError && error.status === 404
}

/** The live chart of a running trade: this trade's entry, stop and targets, and no other lines. */
function LiveChart({ trade }: { trade: Trade }) {
  const { book } = useSharedLivePrices()
  const tickSize = useInstruments()[trade.symbol]?.tickSize
  const [timeframe, setTimeframe] = useChartTimeframe()
  const { bars, loading, error } = useChartBars(
    trade.symbol,
    timeframe,
    book[trade.symbol]?.ticker,
    500,
  )
  const levels = useMemo(() => liveTradesLevels([trade]), [trade])
  const zone = useMemo(() => liveTradeZone(trade, timeframe), [trade, timeframe])
  return (
    <section aria-label="Chart" className="surface space-y-2 p-4">
      <TimeframeTabs value={timeframe} onChange={setTimeframe} />
      {loading && <p className="text-sm text-slate-400">Loading candles…</p>}
      {error && <p className="text-sm text-rose-300">Could not load the candles.</p>}
      <CandleChart
        bars={bars}
        tickSize={tickSize}
        levels={levels}
        zone={zone}
        resetKey={`${trade.id}:${timeframe}`}
        heightClass="h-[26rem]"
      />
    </section>
  )
}

/** A finished trade: the result, the day's chart, why it was taken and what was learned. */
function FinishedTrade({ trade: t, now }: { trade: Trade; now: number }) {
  const tick = useInstruments()[t.symbol]?.tickSize
  const review = useTradeReviews().data?.reviews.find((r) => r.tradeId === t.id)
  const money = finishedMoney(t)
  const points = closedPoints(t)
  const fees = t.fees == null ? NaN : Number(t.fees)
  const tiles = [
    {
      label: 'Result after fees',
      value: money.value === null ? money.text : formatSignedUsd(money.value),
      tone: moneyTone(money.value),
      hint: Number.isFinite(fees) ? `${formatUsd(fees)} fees` : '',
    },
    {
      label: 'Points',
      value: points === null ? '–' : signedPoints(points),
      tone: pointsTone(points),
      hint: 'from entry to exit',
    },
    {
      label: t.entryPrice ? 'Entry' : 'Planned entry',
      value: formatPriceToTick(t.entryPrice ?? t.plannedEntry, tick),
      tone: '',
      hint: whenText(t.openedAt ?? t.createdAt, now),
    },
    {
      label: 'Exit',
      value: formatPriceToTick(t.exitPrice, tick),
      tone: '',
      hint: t.closedAt ? whenText(t.closedAt, now) : '',
    },
  ]
  return (
    <>
      <section aria-label="Result" className="surface">
        <div className="flex flex-wrap items-center gap-2 px-5 pt-4 text-sm">
          <SideBadge sell={t.direction === 'SHORT'} />
          <span className="font-medium">{contractsLine(t)}</span>
          <TradeTypeBadge type={t.tradeType} inferred={t.tradeTypeInferred} />
          <SetupGradeBadge grade={t.setupGrade} riskPct={t.riskPct} />
          <RealMoneyBadge venue={t.venue} />
          <span className="text-slate-300">{tradeResult(t).text}</span>
        </div>
        <dl className="metric-strip grid grid-cols-2 gap-y-4 lg:grid-cols-4">
          {tiles.map((tile) => (
            <div key={tile.label} className="metric">
              <dt className="text-xs text-slate-400">{tile.label}</dt>
              <dd className={`mt-1 text-2xl font-semibold tabular-nums ${tile.tone}`}>
                {tile.value}
              </dd>
              {tile.hint && <dd className="text-xs text-slate-500">{tile.hint}</dd>}
            </div>
          ))}
        </dl>
        <p className="px-5 pb-4 text-xs text-slate-400 tabular-nums">
          Planned stop {formatPriceToTick(t.stopPrice, tick)} · Planned target{' '}
          {formatPriceToTick(t.takeProfitPrice, tick)}
          {t.riskAmount && ` · Risked ${formatUsd(Number(t.riskAmount))} before fees`}
        </p>
      </section>
      {/* Without a fill there is nothing to mark on a chart. */}
      {t.openedAt && <Film trade={t} now={now} />}
      <section aria-label="Why it was taken" className="surface space-y-2 p-5">
        <h2 className="card-title">Why it was taken</h2>
        <StrategyLine strategy={t.strategy} reason explain />
        <TradeOpinionNote decisionId={t.decisionId} strategy={t.strategy} />
        <Link
          to={`/insights/${t.decisionId}`}
          className="inline-block text-sm text-sky-300 hover:underline"
        >
          Everything the AI saw
        </Link>
      </section>
      {review && (
        <section aria-label="What the autopilot learned" className="surface space-y-2 p-5">
          <h2 className="card-title">What the autopilot learned</h2>
          <TradeReviewNote review={review} />
        </section>
      )}
    </>
  )
}

/** The trade's steps as a plain list. */
function Steps({ id, now }: { id: number; now: number }) {
  return (
    <section aria-label="What happened" className="surface p-5">
      <h2 className="card-title">What happened</h2>
      <TradeSteps id={id} now={now} />
    </section>
  )
}

/** The finished trade candle by candle (ADR-0206); without its prices, the steps alone. */
function Film({ trade: t, now }: { trade: Trade; now: number }) {
  const tick = useInstruments()[t.symbol]?.tickSize
  const film = useQuery({
    queryKey: ['autopilot', 'trade', t.id, 'film'],
    queryFn: () => fetchTradeFilm(t.id),
    staleTime: 300_000,
    retry: (count, error) => !(error instanceof ApiError) && count < 2,
  })
  const money = finishedMoney(t)
  const result = money.value === null ? 'Exit' : formatSignedUsd(money.value)
  const filmed = useMemo(() => filmedTrade(t, result), [t, result])
  if (film.isPending) {
    return (
      <section aria-label="Playback" className="surface p-4">
        <p className="text-sm text-slate-400">Loading the prices of this trade…</p>
      </section>
    )
  }
  if (!film.data?.candles.length || !filmed) {
    return (
      <>
        <section aria-label="Playback" className="surface p-4">
          <p className="text-sm text-slate-400">
            The prices of this trade are not available now, so it cannot be played back.
          </p>
        </section>
        <Steps id={t.id} now={now} />
      </>
    )
  }
  return (
    <section aria-label="Playback" className="surface p-4">
      <TradeFilmPlayer
        film={film.data}
        steps={film.data.steps}
        trade={filmed}
        title={assetName(t.symbol)}
        tickSize={tick}
        digits={filmed.entry < 10_000 ? 1 : 0}
      />
    </section>
  )
}

/** The trader's own note; the form waits for the saved one, so it never starts empty over it. */
function TradeNote({ id }: { id: number }) {
  const notes = useQuery({
    queryKey: [...TRADE_NOTES_KEY, [id]],
    queryFn: () => fetchTradeNotes([id]),
  })
  return (
    <section aria-label="Your note" className="surface p-5">
      <h2 className="card-title">Your note</h2>
      {notes.isPending && <p className="text-sm text-slate-400">Loading…</p>}
      {notes.isError && !notes.data && (
        <p className="text-sm text-rose-300">Could not load your note.</p>
      )}
      {notes.data && (
        <TradeNoteEditor key={id} tradeId={id} note={notes.data.find((n) => n.tradeId === id)} />
      )}
    </section>
  )
}
