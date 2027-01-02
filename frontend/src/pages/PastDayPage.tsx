import { useQuery } from '@tanstack/react-query'
import { useMemo, useState } from 'react'
import { useSearchParams } from 'react-router'
import { ApiError } from '../api/http'
import {
  fetchPastDay,
  fetchPastDayAi,
  fetchPastDayMarkets,
  fetchPastDayOptions,
} from '../api/pastDayApi'
import type { PastDay, PastDayAi, PastDayMarket } from '../api/pastDayTypes'
import { CandleChart } from '../components/CandleChart'
import { PageTabs } from '../components/PageTabs'
import { WorkspaceTitle } from '../components/Workspace'
import { AiPart } from '../components/pastday/AiPart'
import { DayChain } from '../components/pastday/DayChain'
import { DeskSummary } from '../components/pastday/DeskSummary'
import { Feed } from '../components/pastday/Feed'
import { HardestDays } from '../components/pastday/HardestDays'
import { HiddenDayGame } from '../components/pastday/HiddenDayGame'
import { Positions, tradeKey } from '../components/pastday/Positions'
import { PracticeCard } from '../components/pastday/PracticeCard'
import { PracticeGame } from '../components/pastday/PracticeGame'
import { useReplayClock } from '../hooks/useReplayClock'
import { CHARTS_TABS, ZERODHA_CHARTS_TABS } from '../lib/areas'
import { deskTotals, positionsAt } from '../lib/dayDesk'
import { clockText, seconds, SPEEDS } from '../lib/dayReplay'
import { yearLabel } from '../lib/hardDays'
import {
  aiKey,
  closedBars,
  dayLabel,
  dayLines,
  dayMarkers,
  dayZone,
  momentsOf,
  pastDayBars,
  type Trader,
} from '../lib/pastDay'

/** The three ways to use a past day, with what each is for. */
const MODES = {
  WATCH: {
    name: 'Watch a day',
    about:
      'Pick a closed day and watch it as if it were live. Your strategies and the AI trade it without knowing what comes next.',
  },
  PLAY: {
    name: 'You against the AI',
    about:
      'You get a past day without being told which one, and trade it yourself. At the end you see how your strategies and the AI did on the same day.',
  },
  HARDEST: {
    name: 'Hardest days',
    about:
      'The days this market moved most, and what your strategies would have done to your account on each. See the damage here before real money is at risk.',
  },
} as const

/** How often a run of the AI is looked at, in milliseconds. */
const POLL_MS = 15_000

/** Playback starts this long after the open, so there are candles to look at. */
const WARM_UP_SECONDS = 30 * 60

/** Most candles in view: all of an index's day, half a day of Bitcoin or gold. */
const FRAME = 144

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
  const [mode, setMode] = useState<keyof typeof MODES>('WATCH')
  // Today's practice round has an address of its own, for the card on Home (ADR-0205).
  const [params, setParams] = useSearchParams()
  const practising = params.has('practice')
  const [key, setKey] = useState<string | null>(null)
  const [chosenDay, setChosenDay] = useState<string | null>(null)
  const market = own.find((m) => m.key === key) ?? own[0]
  // A hard day is older than the listed ones and belongs to one market only.
  const [hardDay, setHardDay] = useState<{ market: string; day: string } | null>(null)
  const old = hardDay && hardDay.market === market?.key ? hardDay.day : null
  const choices = old && !market?.days.includes(old) ? [...market!.days, old] : market?.days
  const day = choices?.find((d) => d === chosenDay) ?? choices?.[0] ?? null
  const watching = mode === 'WATCH' && !practising
  const past = useQuery({
    queryKey: ['past-day', market?.key, day],
    queryFn: () => fetchPastDay(market!.key, day!),
    enabled: market != null && day != null && watching,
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
          {practising
            ? 'Your practice for today: one past day, without being told which one. Trade it as if it were live.'
            : MODES[mode].about}{' '}
          Nothing here is a real order or counts in your results.
        </p>
        {market && day && (
          <div className="flex flex-wrap items-center gap-3">
            <div role="group" aria-label="What to do" className="segments">
              {(Object.keys(MODES) as (keyof typeof MODES)[]).map((m) => (
                <button
                  key={m}
                  type="button"
                  aria-pressed={m === mode && !practising}
                  onClick={() => {
                    setMode(m)
                    setParams({})
                  }}
                >
                  {MODES[m].name}
                </button>
              ))}
            </div>
            {!practising && (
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
            )}
            {watching && (
              <label className="flex items-center gap-2 text-xs text-slate-400">
                Day
                <select
                  value={day}
                  onChange={(e) => setChosenDay(e.target.value)}
                  className="rounded-md border border-slate-700 bg-slate-900 px-2 py-1.5 text-sm text-white"
                >
                  {(choices ?? []).map((d) => (
                    <option key={d} value={d}>
                      {d === old ? yearLabel(d) : dayLabel(d)}
                    </option>
                  ))}
                </select>
              </label>
            )}
          </div>
        )}
      </div>
      {practising && market && <PracticeGame account={account} markets={own} />}
      {mode === 'PLAY' && !practising && market && (
        <>
          <PracticeCard account={account} />
          <HiddenDayGame key={market.key} market={market} markets={own} />
        </>
      )}
      {mode === 'HARDEST' && !practising && market && (
        <HardestDays
          key={market.key}
          market={market}
          onWatch={(d) => {
            setHardDay({ market: market.key, day: d })
            setChosenDay(d)
            setMode('WATCH')
          }}
        />
      )}
      {watching && problem && (
        <p
          role="alert"
          className="rounded-lg border border-rose-500/40 bg-rose-500/10 p-4 text-sm text-rose-200"
        >
          {problem instanceof ApiError && problem.detail
            ? problem.detail
            : 'This day could not be loaded. Try again in a minute.'}
        </p>
      )}
      {watching && !problem && !past.data && (
        <p className="surface p-4 text-sm text-slate-400">
          Loading the day’s prices and trading it. The first time can take up to half a minute.
        </p>
      )}
      {watching && past.data && day && (
        <Player key={`${past.data.market.key}-${day}`} past={past.data} day={day} ai={ai.data} />
      )}
    </div>
  )
}

/**
 * The day as a live trading screen (ADR-0213): each trader's money, the chart with its controls, open
 * and closed trades, and beside them the option chain and everything that happened so far.
 */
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
  const rulesNow = positionsAt(past.rules.trades, bars, clock, opens, closes)
  const aiNow = aiTrades && positionsAt(aiTrades.trades, bars, clock, opens, closes)
  const positions = who === 'AI' && aiNow ? aiNow : rulesNow
  // The trade drawn on the chart: the one picked, else the newest that still runs.
  const [picked, setPicked] = useState<string | null>(null)
  const onChart = positions.find((p) => tradeKey(p) === picked) ?? positions.findLast((p) => p.open)
  const withOptions = currency === 'INR'
  const options = useQuery({
    queryKey: ['past-day', past.market.key, day, 'options'],
    queryFn: () => fetchPastDayOptions(past.market.key, day),
    enabled: withOptions,
    staleTime: Infinity,
    retry: false,
  })
  const [side, setSide] = useState<'OPTIONS' | 'FEED'>('OPTIONS')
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
    <div className="grid gap-4 lg:grid-cols-[minmax(0,1fr)_23rem]">
      <div className="min-w-0 space-y-4">
        <div className="grid items-start gap-3 md:grid-cols-2">
          {aiNow ? (
            <DeskSummary
              who="AI"
              totals={deskTotals(aiNow)}
              currency={currency}
              selected={who === 'AI'}
              onSelect={() => setShown('AI')}
            />
          ) : (
            ai && <AiPart market={past.market.key} day={day} ai={ai} />
          )}
          <DeskSummary
            who="RULES"
            totals={deskTotals(rulesNow)}
            currency={currency}
            selected={who === 'RULES'}
            onSelect={aiNow ? () => setShown('RULES') : undefined}
          />
        </div>
        <div className="overflow-hidden surface">
          <CandleChart
            bars={bars}
            levels={dayLines(onChart?.trade)}
            markers={dayMarkers(drawn, bars, clock, currency)}
            zone={dayZone(onChart?.trade, bars)}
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
        <Positions
          positions={positions}
          selected={onChart ? tradeKey(onChart) : null}
          onSelect={setPicked}
          over={over}
          market={past.market.name}
          zone={zone}
          closes={closes}
          currency={currency}
        />
        {aiNow && ai && <AiPart market={past.market.key} day={day} ai={ai} />}
        <ul className="list-disc space-y-1 pl-5 text-xs text-slate-400">
          {[...new Set([...past.rules.notes, ...(aiTrades?.notes ?? [])])].map((n) => (
            <li key={n}>{n}</li>
          ))}
          <li>One day shows how the trading works. It says little about whether it earns money.</li>
        </ul>
      </div>
      <div className="min-w-0 space-y-3 self-start">
        {withOptions && (
          <div role="group" aria-label="Beside the chart" className="segments w-fit">
            <button
              type="button"
              aria-pressed={side === 'OPTIONS'}
              onClick={() => setSide('OPTIONS')}
            >
              Option chain
            </button>
            <button type="button" aria-pressed={side === 'FEED'} onClick={() => setSide('FEED')}>
              What happened
            </button>
          </div>
        )}
        {withOptions && side === 'OPTIONS' ? (
          <section aria-label="Option chain" className="surface p-4">
            {options.data ? (
              <DayChain chains={options.data} positions={positions} clock={clock} zone={zone} />
            ) : (
              <p className="text-sm text-slate-400">
                {options.isError ? 'The option prices could not be loaded.' : 'Loading…'}
              </p>
            )}
          </section>
        ) : (
          <Feed moments={moments.filter((m) => m.at <= clock)} zone={zone} />
        )}
      </div>
    </div>
  )
}
