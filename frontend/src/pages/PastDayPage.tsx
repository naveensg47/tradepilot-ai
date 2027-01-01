import { useQuery } from '@tanstack/react-query'
import { useEffect, useMemo, useRef, useState } from 'react'
import { ApiError } from '../api/http'
import { fetchPastDay, fetchPastDayAi, fetchPastDayMarkets } from '../api/pastDayApi'
import type { PastDay, PastDayAi, PastDayMarket, PastDayTrade } from '../api/pastDayTypes'
import { CandleChart } from '../components/CandleChart'
import { PageTabs } from '../components/PageTabs'
import { TradeTypeBadge } from '../components/TradeTypeBadge'
import { WorkspaceTitle } from '../components/Workspace'
import { AiPart } from '../components/pastday/AiPart'
import { useReplayClock } from '../hooks/useReplayClock'
import { CHARTS_TABS, ZERODHA_CHARTS_TABS } from '../lib/areas'
import { clockText, seconds, SPEEDS } from '../lib/dayReplay'
import { moneyTone } from '../lib/money'
import {
  aiKey,
  closedBars,
  dayLines,
  dayMarkers,
  dayMoney,
  dayPrice,
  dayZone,
  END_LABELS,
  endKnown,
  momentsOf,
  openedBy,
  pastDayBars,
  runningTrade,
  scoreAt,
  TRADER_NAMES,
  type PastDayMoment,
  type PastDayScore,
  type Trader,
} from '../lib/pastDay'

/** How often a run of the AI is looked at, in milliseconds. */
const POLL_MS = 15_000

/** Playback starts this long after the open, so there are candles to look at. */
const WARM_UP_SECONDS = 30 * 60

/** Most candles in view: all of an index's day, half a day of Bitcoin or gold. */
const FRAME = 144

/** A day in the picker, for example "Wed 30 Dec". */
function dayLabel(iso: string): string {
  return new Date(`${iso}T00:00:00Z`).toLocaleDateString('en-GB', {
    weekday: 'short',
    day: 'numeric',
    month: 'short',
    timeZone: 'UTC',
  })
}

/**
 * Trade a past day (/past-day and /zerodha/past-day, ADR-0200): a closed day plays as if it were
 * happening now. The strategies, and the AI once the trader starts it, decide with only what was
 * known at each moment. One page for every account.
 *
 * @param account whose markets are offered
 */
export function PastDayPage({ account }: { account: PastDayMarket['account'] }) {
  const markets = useQuery({
    queryKey: ['past-day', 'markets'],
    queryFn: fetchPastDayMarkets,
    staleTime: 300_000,
  })
  const own = (markets.data ?? []).filter((m) => m.account === account)
  const [key, setKey] = useState<string | null>(null)
  const [chosenDay, setChosenDay] = useState<string | null>(null)
  const market = own.find((m) => m.key === key) ?? own[0]
  const day =
    market?.days.find((d) => d === chosenDay) ?? (market ? market.days[0] : undefined) ?? null
  const past = useQuery({
    queryKey: ['past-day', market?.key, day],
    queryFn: () => fetchPastDay(market!.key, day!),
    enabled: market != null && day != null,
    staleTime: 300_000,
    retry: false,
  })
  const ai = useQuery({
    queryKey: aiKey(market?.key ?? '', day ?? ''),
    queryFn: () => fetchPastDayAi(market!.key, day!),
    // Both need the same prices; the second request then finds them loaded.
    enabled: past.isSuccess,
    refetchInterval: (q) => {
      const status = q.state.data?.run?.status
      return status === 'WAITING' || status === 'ASKED' ? POLL_MS : false
    },
  })
  const problem = markets.error ?? past.error

  return (
    <div className="space-y-4">
      <WorkspaceTitle
        area={account === 'DELTA' ? 'Prices and charts' : 'Zerodha'}
        title="Trade a past day"
      />
      <PageTabs label="Charts" tabs={account === 'DELTA' ? CHARTS_TABS : ZERODHA_CHARTS_TABS} />
      <div className="flex flex-wrap items-end justify-between gap-3">
        <p className="max-w-2xl text-sm text-slate-400">
          Pick a closed day and watch it as if it were live. Your strategies and the AI trade it
          without knowing what comes next. Nothing here is a real order or counts in your results.
        </p>
        {market && day && (
          <div className="flex flex-wrap items-center gap-3">
            <div role="group" aria-label="Market" className="segments">
              {own.map((m) => (
                <button
                  key={m.key}
                  type="button"
                  aria-pressed={m === market}
                  onClick={() => setKey(m.key)}
                >
                  {m.name}
                </button>
              ))}
            </div>
            <label className="flex items-center gap-2 text-xs text-slate-400">
              Day
              <select
                value={day}
                onChange={(e) => setChosenDay(e.target.value)}
                className="rounded-md border border-slate-700 bg-slate-900 px-2 py-1.5 text-sm text-white"
              >
                {market.days.map((d) => (
                  <option key={d} value={d}>
                    {dayLabel(d)}
                  </option>
                ))}
              </select>
            </label>
          </div>
        )}
      </div>
      {problem && (
        <p
          role="alert"
          className="rounded-lg border border-rose-500/40 bg-rose-500/10 p-4 text-sm text-rose-200"
        >
          {problem instanceof ApiError && problem.detail
            ? problem.detail
            : 'This day could not be loaded. Try again in a minute.'}
        </p>
      )}
      {!problem && !past.data && (
        <p className="surface p-4 text-sm text-slate-400">
          Loading the day’s prices and trading it. The first time can take up to half a minute.
        </p>
      )}
      {past.data && day && (
        <Player key={`${past.data.market.key}-${day}`} past={past.data} day={day} ai={ai.data} />
      )}
    </div>
  )
}

/** The chart, the playback controls, the score and everything that happened so far. */
function Player({ past, day, ai }: { past: PastDay; day: string; ai: PastDayAi | undefined }) {
  const { zone, currency } = past.chart
  const opens = seconds(past.chart.opens)
  const closes = seconds(past.chart.closes)
  const { clock, playing, speed, play, pause, seek, setSpeed } = useReplayClock(
    opens + WARM_UP_SECONDS,
    closes,
    300,
  )
  const aiTrades = ai?.result ?? null
  const [shown, setShown] = useState<Trader | null>(null)
  // The AI is what the trader came for, so it is drawn first once it has traded.
  const who: Trader = shown ?? (aiTrades ? 'AI' : 'RULES')
  const drawn = (who === 'AI' ? aiTrades?.trades : null) ?? past.rules.trades
  const all = useMemo(() => pastDayBars(past), [past])
  const count = closedBars(all, clock).length
  const bars = useMemo(() => all.slice(0, count), [all, count])
  const running = runningTrade(drawn, clock)
  const moments = useMemo(
    () =>
      [
        ...momentsOf('RULES', past.rules, currency),
        ...(ai?.result ? momentsOf('AI', ai.result, currency, ai.reads) : []),
      ].sort((a, b) => a.at - b.at),
    [past, ai, currency],
  )
  const next = moments.find((m) => m.at > clock && m.at <= closes)
  const over = clock >= closes

  return (
    <div className="grid gap-4 lg:grid-cols-[minmax(0,1fr)_22rem]">
      <div className="min-w-0 space-y-4">
        <div className="grid gap-3 sm:grid-cols-2">
          <ScoreCard
            who="RULES"
            score={scoreAt(past.rules.trades, clock, closes)}
            currency={currency}
          />
          {aiTrades && (
            <ScoreCard
              who="AI"
              score={scoreAt(aiTrades.trades, clock, closes)}
              currency={currency}
            />
          )}
        </div>
        <div className="overflow-hidden surface">
          <CandleChart
            bars={bars}
            levels={dayLines(running)}
            markers={dayMarkers(drawn, bars, clock, currency)}
            zone={dayZone(running, bars)}
            resetKey={`${past.market.key}-${day}`}
            title={`${past.market.name} · 5m · ${dayLabel(day)}`}
            heightClass="h-[26rem]"
            frame={Math.min(all.length, FRAME)}
            emas={[]}
            showVolume={false}
          />
        </div>
        <div className="flex flex-wrap items-center gap-3 surface p-3">
          <button
            type="button"
            onClick={playing ? pause : play}
            className="w-20 rounded-md bg-sky-600 px-3 py-1.5 text-sm font-medium text-white hover:bg-sky-500"
          >
            {playing ? 'Pause' : 'Play'}
          </button>
          <div role="group" aria-label="Speed" className="segments">
            {SPEEDS.map((s) => (
              <button key={s} type="button" aria-pressed={speed === s} onClick={() => setSpeed(s)}>
                {s}x
              </button>
            ))}
          </div>
          <button
            type="button"
            disabled={!next}
            onClick={() => next && seek(next.at)}
            className="rounded-md border border-slate-700 px-3 py-1.5 text-sm text-slate-200 hover:bg-slate-800 disabled:opacity-40"
          >
            Next event
          </button>
          <button
            type="button"
            disabled={over}
            onClick={() => {
              pause()
              seek(closes)
            }}
            className="rounded-md border border-slate-700 px-3 py-1.5 text-sm text-slate-200 hover:bg-slate-800 disabled:opacity-40"
          >
            Show the result
          </button>
          {aiTrades && (
            <div role="group" aria-label="Trades on the chart" className="segments">
              {(['AI', 'RULES'] as const).map((w) => (
                <button key={w} type="button" aria-pressed={w === who} onClick={() => setShown(w)}>
                  {TRADER_NAMES[w]}
                </button>
              ))}
            </div>
          )}
          <span aria-label="Time of day" className="ml-auto text-lg text-white tabular-nums">
            {over ? 'Day over' : clockText(clock, zone)}{' '}
            {!over && <span className="text-xs text-slate-400">IST</span>}
          </span>
          <input
            type="range"
            aria-label="Move through the day"
            min={opens}
            max={closes}
            step={60}
            value={Math.floor(clock)}
            onChange={(e) => seek(Number(e.target.value))}
            className="w-full accent-sky-500"
          />
        </div>
        {ai && <AiPart market={past.market.key} day={day} ai={ai} />}
        <Trades
          who={who}
          trades={openedBy(drawn, clock)}
          clock={clock}
          closes={closes}
          zone={zone}
          currency={currency}
        />
        <ul className="list-disc space-y-1 pl-5 text-xs text-slate-400">
          {[...new Set([...past.rules.notes, ...(aiTrades?.notes ?? [])])].map((n) => (
            <li key={n}>{n}</li>
          ))}
          <li>One day shows how the trading works. It says little about whether it earns money.</li>
        </ul>
      </div>
      <Feed moments={moments.filter((m) => m.at <= clock)} zone={zone} />
    </div>
  )
}

/** One trader's result so far. */
function ScoreCard({
  who,
  score,
  currency,
}: {
  who: Trader
  score: PastDayScore
  currency: 'USD' | 'INR'
}) {
  return (
    <section aria-label={`${TRADER_NAMES[who]} so far`} className="surface p-4">
      <h2 className="text-xs text-slate-400">{TRADER_NAMES[who]}</h2>
      <p className={`text-2xl font-semibold tabular-nums ${moneyTone(score.money)}`}>
        {dayMoney(score.money, currency)}
      </p>
      <p className="text-xs text-slate-400">
        {score.ended === 0 ? 'No trade ended yet' : `${score.won} of ${score.ended} won`}
        {score.running > 0 && `, ${score.running} running`}
      </p>
    </section>
  )
}

/** Trades opened so far; how one ended shows only once it had. */
function Trades({
  who,
  trades,
  clock,
  closes,
  zone,
  currency,
}: {
  who: Trader
  trades: readonly PastDayTrade[]
  clock: number
  closes: number
  zone: string
  currency: 'USD' | 'INR'
}) {
  return (
    <section aria-label="Trades so far" className="surface p-4">
      <h2 className="card-title">
        {who === 'AI' ? 'The AI’s trades' : 'Trades of your strategies'}
      </h2>
      {trades.length === 0 ? (
        <p className="mt-2 text-sm text-slate-400">
          {clock >= closes ? 'No trade on this day.' : 'No trade yet.'}
        </p>
      ) : (
        <ul className="mt-2 divide-y divide-slate-800 text-sm tabular-nums">
          {trades.map((t) => {
            const known = endKnown(t, clock, closes)
            return (
              <li
                key={`${t.openedAt}-${t.type}-${t.strategy}`}
                className="flex flex-wrap items-center gap-x-3 gap-y-1 py-2.5"
              >
                <span className="text-slate-400">{clockText(seconds(t.openedAt), zone)}</span>
                <span className={t.side === 'BUY' ? 'text-emerald-300' : 'text-rose-300'}>
                  {t.side === 'BUY' ? 'Buy' : 'Sell'}
                </span>
                <TradeTypeBadge type={t.type} />
                <span className="text-slate-300">{t.strategy}</span>
                <span className="text-slate-400">
                  {dayPrice(t.entry)}
                  {known && t.exit != null && ` → ${dayPrice(t.exit)}`}
                </span>
                <span className="ml-auto flex items-baseline gap-3">
                  <span className="text-xs text-slate-400">
                    {known ? END_LABELS[t.ended] : 'Running'}
                    {known &&
                      t.closedAt &&
                      seconds(t.closedAt) > closes &&
                      ` on ${dayLabel(t.closedAt.slice(0, 10))}`}
                  </span>
                  {known && (
                    <span className={`font-semibold ${moneyTone(t.money)}`}>
                      {dayMoney(t.money, currency)}
                    </span>
                  )}
                </span>
              </li>
            )
          })}
        </ul>
      )}
    </section>
  )
}

/** What happened up to now, newest first. */
function Feed({ moments, zone }: { moments: readonly PastDayMoment[]; zone: string }) {
  const top = useRef<HTMLOListElement | null>(null)
  useEffect(() => {
    top.current?.scrollTo?.({ top: 0 })
  }, [moments.length])
  return (
    <aside aria-label="What happened so far" className="self-start surface p-4">
      <h2 className="card-title">What happened so far</h2>
      {moments.length === 0 ? (
        <p className="mt-2 text-sm text-slate-400">Nothing yet. Press Play.</p>
      ) : (
        <ol ref={top} className="mt-2 max-h-[44rem] space-y-3 overflow-y-auto text-sm">
          {moments.toReversed().map((m, i) => (
            <li key={`${m.at}-${m.who}-${moments.length - i}`}>
              <p className="text-slate-200">
                <span className="text-xs text-slate-400 tabular-nums">{clockText(m.at, zone)}</span>{' '}
                <span className={`font-medium ${m.money == null ? '' : moneyTone(m.money)}`}>
                  {m.title}
                </span>
                <span className="ml-2 text-xs text-slate-500">{TRADER_NAMES[m.who]}</span>
              </p>
              <p className="text-xs leading-snug text-slate-400">{m.text}</p>
            </li>
          ))}
        </ol>
      )}
    </aside>
  )
}
