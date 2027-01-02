import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useEffect, useMemo, useRef, useState, type ReactNode } from 'react'
import { ApiError } from '../../api/http'
import type { TradeType } from '../../api/autopilotTypes'
import {
  fetchGames,
  fetchHiddenDay,
  fetchPastDay,
  fetchPastDayAi,
  finishGame,
  playOrders,
} from '../../api/pastDayApi'
import type {
  PastDay,
  PastDayGame,
  PastDayMarket,
  PastDayOrder,
  PastDayResult,
} from '../../api/pastDayTypes'
import { useReplayClock } from '../../hooks/useReplayClock'
import { deskTotals, positionsAt } from '../../lib/dayDesk'
import { clockText, seconds, SPEEDS, type Speed } from '../../lib/dayReplay'
import {
  closedByHand,
  ENOUGH_DAYS,
  gameTally,
  goingIn,
  neutralShift,
  orderAt,
  runningOwn,
  typesOf,
  usualPoints,
} from '../../lib/hiddenDay'
import { moneyTone } from '../../lib/money'
import {
  aiKey,
  closedBars,
  dayLabel,
  dayLines,
  dayMarkers,
  dayMoney,
  dayPrice,
  dayZone,
  momentsOf,
  pastDayBars,
  TRADER_NAMES,
  type Trader,
} from '../../lib/pastDay'
import { TRADE_TYPE_LABELS } from '../../lib/tradeTypes'
import { CandleChart } from '../CandleChart'
import { AiPart } from './AiPart'
import { DeskSummary } from './DeskSummary'
import { Feed } from './Feed'
import { Positions, tradeKey } from './Positions'

/** Playback starts this long after the open, so there are candles to judge by. */
const WARM_UP_SECONDS = 30 * 60

/** Most candles in view. */
const FRAME = 144

const GAMES = ['past-day', 'games'] as const
const PRACTICE = ['past-day', 'practice'] as const

/** The server's explanation when it gave one. */
function errorText(error: unknown, otherwise: string): string {
  return error instanceof ApiError && error.detail ? error.detail : otherwise
}

/**
 * "You against the AI" (ADR-0203): the server picks a past day, the user trades it without being
 * told which one, and at the end sees the day's date and how the strategies and the AI did on it.
 */
export function HiddenDayGame({
  market,
  markets,
}: {
  market: PastDayMarket
  markets: readonly PastDayMarket[]
}) {
  const [round, setRound] = useState(0)
  const hidden = useQuery({
    queryKey: ['past-day', market.key, 'hidden', round],
    queryFn: () => fetchHiddenDay(market.key),
    // The same day until the user asks for another one, but a fresh one on the next visit.
    staleTime: Infinity,
    gcTime: 0,
    retry: false,
  })
  const day = hidden.data?.day
  const past = useQuery({
    queryKey: ['past-day', market.key, day],
    queryFn: () => fetchPastDay(market.key, day!),
    enabled: day != null,
    staleTime: Infinity,
    retry: false,
  })
  const problem = hidden.error ?? past.error
  return (
    <div className="space-y-4">
      {problem ? (
        <LoadProblem error={problem} />
      ) : past.data && day ? (
        <Board
          key={`${market.key}-${round}`}
          past={past.data}
          day={day}
          after={
            <button
              type="button"
              onClick={() => setRound((r) => r + 1)}
              className="rounded-md bg-sky-600 px-4 py-2 text-sm font-semibold text-white hover:bg-sky-500"
            >
              Play another day
            </button>
          }
        />
      ) : (
        <PickingDay />
      )}
      <GameRecord markets={markets} />
    </div>
  )
}

/** Why a hidden day is not there. */
export function LoadProblem({ error }: { error: unknown }) {
  return (
    <p
      role="alert"
      className="rounded-lg border border-rose-500/40 bg-rose-500/10 p-4 text-sm text-rose-200"
    >
      {errorText(error, 'The hidden day could not be loaded. Try again in a minute.')}
    </p>
  )
}

/** Shown while the server picks a day and loads it. */
export function PickingDay() {
  return (
    <p className="surface p-4 text-sm text-slate-400">
      Picking a day and loading its prices. The first time can take up to half a minute.
    </p>
  )
}

/**
 * One game: the chart, the order ticket and, when the day is over, the result.
 *
 * @param after shown with the result once the day is over
 * @param speed playback speed to start with
 */
export function Board({
  past,
  day,
  after,
  speed: startSpeed = 60,
}: {
  past: PastDay
  day: string
  after: ReactNode
  speed?: Speed
}) {
  const client = useQueryClient()
  const { zone, currency } = past.chart
  const key = past.market.key
  const opens = seconds(past.chart.opens)
  const closes = seconds(past.chart.closes)
  const { clock, playing, speed, play, pause, seek, setSpeed } = useReplayClock(
    opens + WARM_UP_SECONDS,
    closes,
    startSpeed,
  )
  const over = clock >= closes
  const [orders, setOrders] = useState<PastDayOrder[]>([])
  const [own, setOwn] = useState<PastDayResult | null>(null)
  const [shown, setShown] = useState<Trader>('OWN')

  const send = useMutation({
    mutationFn: (next: PastDayOrder[]) => playOrders(key, day, next),
    onSuccess: (result, next) => {
      setOrders(next)
      setOwn(result)
    },
  })
  const finish = useMutation({
    mutationFn: () => finishGame(key, day, orders),
    onSuccess: (games) => {
      client.setQueryData(GAMES, games)
      // The day may have been today's practice round (ADR-0205).
      void client.invalidateQueries({ queryKey: PRACTICE })
    },
  })
  const ai = useQuery({
    queryKey: aiKey(key, day),
    queryFn: () => fetchPastDayAi(key, day),
    refetchInterval: (q) => {
      const status = q.state.data?.run?.status
      return status === 'WAITING' || status === 'ASKED' ? 15_000 : false
    },
  })

  // The result is stored once, when the day has run out.
  const stored = useRef(false)
  const store = finish.mutate
  useEffect(() => {
    if (over && !stored.current) {
      stored.current = true
      store()
    }
  }, [over, store])
  // An AI that answers after the game still gets its place in the record.
  const aiResult = ai.data?.result ?? null
  const finished = finish.isSuccess
  useEffect(() => {
    if (finished && aiResult) void client.invalidateQueries({ queryKey: GAMES })
  }, [finished, aiResult, client])

  /** Sends all orders again; the day waits meanwhile, so nothing is missed. */
  const submit = (next: PastDayOrder[]) => {
    const wasPlaying = playing
    pause()
    send.mutate(next, { onSettled: () => wasPlaying && play() })
  }

  const all = useMemo(() => pastDayBars(past), [past])
  const count = closedBars(all, clock).length
  const bars = useMemo(() => all.slice(0, count), [all, count])
  const results: Record<Trader, PastDayResult | null> = {
    OWN: own,
    RULES: past.rules,
    AI: aiResult,
  }
  // The others stay hidden until the end, or they would play the user's hand.
  const who: Trader = over && results[shown] ? shown : 'OWN'
  const trades = results[who]?.trades ?? []
  const standing = (w: Trader) => positionsAt(results[w]?.trades ?? [], bars, clock, opens, closes)
  const positions = standing(who)
  // The trade drawn on the chart: the one picked, else the newest that still runs.
  const [picked, setPicked] = useState<string | null>(null)
  const onChart = positions.find((p) => tradeKey(p) === picked) ?? positions.findLast((p) => p.open)
  const moments = [
    ...(own ? momentsOf('OWN', own, currency) : []),
    ...(over ? momentsOf('RULES', past.rules, currency) : []),
    ...(over && aiResult ? momentsOf('AI', aiResult, currency, ai.data?.reads) : []),
  ]
    .filter((m) => m.at <= clock)
    .sort((a, b) => a.at - b.at)

  // While the day is hidden, the chart shows it on a neutral date.
  const shift = over ? 0 : neutralShift(opens)
  const drawnBars = useMemo(
    () => (shift === 0 ? bars : bars.map((b) => ({ ...b, time: b.time + shift }))),
    [bars, shift],
  )
  const plan = dayZone(onChart?.trade, bars)
  const rivals = (['OWN', 'RULES', 'AI'] as const).filter(
    (w) => w === 'OWN' || (over && results[w]),
  )

  return (
    <div className="grid gap-4 lg:grid-cols-[minmax(0,1fr)_22rem]">
      <div className="min-w-0 space-y-4">
        {over && <Verdict day={day} past={past} own={own} ai={aiResult} after={after} />}
        <div className="grid gap-3 sm:grid-cols-3">
          {rivals.map((w) => (
            <DeskSummary key={w} who={w} totals={deskTotals(standing(w))} currency={currency} />
          ))}
        </div>
        <div className="overflow-hidden surface">
          <CandleChart
            bars={drawnBars}
            levels={dayLines(onChart?.trade)}
            markers={dayMarkers(trades, bars, clock, currency).map((m) => ({
              ...m,
              time: m.time + shift,
            }))}
            zone={plan && { ...plan, from: plan.from + shift }}
            resetKey={`${key}-${day}-${over}`}
            title={`${past.market.name} · 5m · ${over ? dayLabel(day) : 'Hidden day'}`}
            heightClass="h-[26rem]"
            frame={Math.min(all.length, FRAME)}
            emas={[]}
            showVolume={false}
          />
        </div>
        {over ? (
          <div role="group" aria-label="Trades on the chart" className="segments w-fit">
            {rivals.map((w) => (
              <button key={w} type="button" aria-pressed={w === who} onClick={() => setShown(w)}>
                {TRADER_NAMES[w]}
              </button>
            ))}
          </div>
        ) : (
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
                <button
                  key={s}
                  type="button"
                  aria-pressed={speed === s}
                  onClick={() => setSpeed(s)}
                >
                  {s}x
                </button>
              ))}
            </div>
            <button
              type="button"
              disabled={send.isPending}
              onClick={() => seek(clock + 300)}
              className="rounded-md border border-slate-700 px-3 py-1.5 text-sm text-slate-200 hover:bg-slate-800"
            >
              +5 minutes
            </button>
            <button
              type="button"
              disabled={send.isPending}
              onClick={() => {
                pause()
                seek(closes)
              }}
              className="rounded-md border border-slate-700 px-3 py-1.5 text-sm text-slate-200 hover:bg-slate-800"
            >
              End the day
            </button>
            <span aria-label="Time of day" className="ml-auto text-lg text-white tabular-nums">
              {clockText(clock, zone)} <span className="text-xs text-slate-400">IST</span>
            </span>
          </div>
        )}
        {!over && bars.length > 0 && (
          <Ticket
            past={past}
            bars={bars}
            clock={clock}
            own={own}
            orders={orders}
            busy={send.isPending}
            onSubmit={submit}
          />
        )}
        {send.error && (
          <p role="alert" className="text-sm text-rose-300">
            {errorText(send.error, 'The order did not go through. Try again.')}
          </p>
        )}
        {finish.error && (
          <p role="alert" className="text-sm text-rose-300">
            {errorText(finish.error, 'The result could not be saved.')}{' '}
            <button type="button" className="underline" onClick={() => finish.mutate()}>
              Try again
            </button>
          </p>
        )}
        <Positions
          positions={positions}
          selected={onChart ? tradeKey(onChart) : null}
          onSelect={setPicked}
          over={over}
          market={past.market.name}
          zone={zone}
          closes={closes}
          currency={currency}
          hideDates={!over}
        />
        {ai.data && (
          <AiPart
            market={key}
            day={day}
            ai={ai.data}
            doneHint={over ? 'Its trades are above.' : 'You see its trades when the day is over.'}
          />
        )}
        <ul className="list-disc space-y-1 pl-5 text-xs text-slate-400">
          {(own?.notes ?? past.rules.notes).map((n) => (
            <li key={n}>{n}</li>
          ))}
          <li>An order goes in shortly after you place it, as in real trading.</li>
        </ul>
      </div>
      <Feed moments={moments} zone={zone} />
    </div>
  )
}

/** Buy or sell with a stop-loss and a target, and close what runs. */
function Ticket({
  past,
  bars,
  clock,
  own,
  orders,
  busy,
  onSubmit,
}: {
  past: PastDay
  bars: ReturnType<typeof pastDayBars>
  clock: number
  own: PastDayResult | null
  orders: PastDayOrder[]
  busy: boolean
  onSubmit: (orders: PastDayOrder[]) => void
}) {
  const types = typesOf(past.market.account)
  const [type, setType] = useState<TradeType>(types[0] ?? 'INTRADAY')
  // What the user typed; empty follows the market's usual moves.
  const [stop, setStop] = useState('')
  const [target, setTarget] = useState('')
  const usual = usualPoints(bars, type)
  const points = {
    stop: stop === '' ? (usual?.stop ?? 0) : Number(stop),
    target: target === '' ? (usual?.target ?? 0) : Number(target),
  }
  const price = bars.at(-1)!.close
  const running = runningOwn(own, clock)
  const entering = goingIn(own, clock)
  const taken = [...running, ...entering].some((t) => t.type === type)
  const valid = points.stop > 0 && points.target > 0 && points.stop < price && points.target < price

  return (
    <section aria-label="Your order" className="space-y-3 surface p-4">
      <div className="flex flex-wrap items-end gap-3">
        {types.length > 1 && (
          <div role="group" aria-label="Kind of trade" className="segments">
            {types.map((t) => (
              <button
                key={t}
                type="button"
                aria-pressed={t === type}
                onClick={() => {
                  setType(t)
                  setStop('')
                  setTarget('')
                }}
              >
                {TRADE_TYPE_LABELS[t]}
              </button>
            ))}
          </div>
        )}
        <Points label="Stop-loss, points" value={stop} usual={usual?.stop} onChange={setStop} />
        <Points label="Target, points" value={target} usual={usual?.target} onChange={setTarget} />
        {(['BUY', 'SELL'] as const).map((side) => (
          <button
            key={side}
            type="button"
            disabled={busy || taken || !valid}
            onClick={() => onSubmit([...orders, orderAt(clock, price, type, side, points)])}
            className={`rounded-md px-5 py-2 text-sm font-semibold text-white disabled:opacity-40 ${
              side === 'BUY'
                ? 'bg-emerald-700 hover:bg-emerald-600'
                : 'bg-rose-700 hover:bg-rose-600'
            }`}
          >
            {side === 'BUY' ? 'Buy' : 'Sell'}
          </button>
        ))}
      </div>
      <p className="text-xs text-slate-400">
        {entering.length > 0
          ? 'Your order is going in.'
          : taken
            ? 'You have a trade of this kind. Close it before the next one.'
            : `Price now ${dayPrice(price)}. ${
                past.chart.currency === 'INR'
                  ? 'One lot of the weekly option, as the strategies trade.'
                  : 'The size is set so that your stop-loss costs about $100, as for the strategies.'
              }`}
      </p>
      {running.map((t) => (
        <div
          key={`${t.type}-${t.openedAt}`}
          className="flex flex-wrap items-center gap-3 border-t border-slate-800 pt-3 text-sm"
        >
          <span className="text-slate-200">
            {TRADE_TYPE_LABELS[t.type]} {t.side === 'BUY' ? 'buy' : 'sell'} at {dayPrice(t.entry)}
          </span>
          <PointsNow entry={t.entry} price={price} side={t.side} />
          <button
            type="button"
            disabled={busy}
            onClick={() => onSubmit(closedByHand(orders, t, clock))}
            className="ml-auto rounded-md border border-slate-600 px-3 py-1.5 text-slate-200 hover:border-slate-400 disabled:opacity-40"
          >
            Close now
          </button>
        </div>
      ))}
    </section>
  )
}

/** How far a running trade is ahead or behind, before costs. */
function PointsNow({ entry, price, side }: { entry: number; price: number; side: 'BUY' | 'SELL' }) {
  const ahead = (price - entry) * (side === 'BUY' ? 1 : -1)
  return (
    <span className={`tabular-nums ${moneyTone(ahead)}`}>
      {dayPrice(Math.abs(ahead))} points {ahead < 0 ? 'behind' : 'ahead'}
    </span>
  )
}

/** A distance in points; empty means the usual one, which is shown in grey. */
function Points({
  label,
  value,
  usual,
  onChange,
}: {
  label: string
  value: string
  usual: number | undefined
  onChange: (value: string) => void
}) {
  return (
    <label className="text-xs text-slate-400">
      {label}
      <input
        type="number"
        min={0}
        step="any"
        inputMode="decimal"
        value={value}
        placeholder={usual?.toString()}
        onChange={(e) => onChange(e.target.value)}
        className="mt-1 block w-28 rounded-md border border-slate-700 bg-slate-900 px-2 py-1.5 text-sm text-white tabular-nums"
      />
    </label>
  )
}

/** Who did best, and which day it was. */
function Verdict({
  day,
  past,
  own,
  ai,
  after,
}: {
  day: string
  past: PastDay
  own: PastDayResult | null
  ai: PastDayResult | null
  after: ReactNode
}) {
  const sum = (r: PastDayResult | null) => (r?.trades ?? []).reduce((a, t) => a + t.money, 0)
  const mine = sum(own)
  const others = [
    { name: 'your strategies', money: sum(past.rules) },
    ...(ai ? [{ name: 'the AI', money: sum(ai) }] : []),
  ]
  const best = others.reduce((a, b) => (b.money > a.money ? b : a))
  const title =
    mine > best.money
      ? 'You did best'
      : mine === best.money
        ? 'A draw'
        : `${best.name[0]!.toUpperCase()}${best.name.slice(1)} did better`
  const money = (v: number) => dayMoney(v, past.chart.currency)
  return (
    <section
      aria-label="Result"
      className="flex flex-wrap items-center justify-between gap-3 surface p-4"
    >
      <div>
        <h2 className="text-lg font-semibold text-white">{title}</h2>
        <p className="text-sm text-slate-300">
          It was {dayLabel(day)}. You: {money(mine)}.{' '}
          {others
            .map((o) => `${o.name[0]!.toUpperCase()}${o.name.slice(1)}: ${money(o.money)}.`)
            .join(' ')}
        </p>
      </div>
      {after}
    </section>
  )
}

/** The score over all finished days of the account's markets. */
export function GameRecord({ markets }: { markets: readonly PastDayMarket[] }) {
  const games = useQuery({ queryKey: GAMES, queryFn: fetchGames })
  const names = new Map(markets.map((m) => [m.key, m.name]))
  const list: readonly PastDayGame[] = (games.data ?? []).filter((g) => names.has(g.market))
  if (list.length === 0) return null
  const t = gameTally(list)
  return (
    <section aria-label="Your record" className="surface p-4">
      <h2 className="card-title">Your record</h2>
      <p className="mt-1 text-sm text-slate-300">
        You beat your strategies on {t.beatRules} of {t.days} {t.days === 1 ? 'day' : 'days'}
        {t.aiDays > 0 && ` and the AI on ${t.beatAi} of ${t.aiDays}`}.
        {t.days < ENOUGH_DAYS && ` Below ${ENOUGH_DAYS} days this is mostly luck.`}
      </p>
      <div className="mt-3 overflow-x-auto">
        <table className="w-full min-w-96 text-left text-sm tabular-nums">
          <thead className="text-xs text-slate-400">
            <tr>
              <th className="py-1 font-normal">Day</th>
              <th className="py-1 font-normal">You</th>
              <th className="py-1 font-normal">Strategies</th>
              <th className="py-1 font-normal">The AI</th>
            </tr>
          </thead>
          <tbody className="divide-y divide-slate-800">
            {list.slice(0, 20).map((g) => (
              <tr key={`${g.market}-${g.day}`}>
                <td className="py-2 text-slate-300">
                  {dayLabel(g.day)}{' '}
                  <span className="text-xs text-slate-500">{names.get(g.market)}</span>
                </td>
                {[g.own, g.rules, g.ai].map((s, i) => (
                  <td key={i} className={`py-2 ${s ? moneyTone(s.money) : 'text-slate-500'}`}>
                    {s ? dayMoney(s.money, g.currency) : 'Did not trade it'}
                  </td>
                ))}
              </tr>
            ))}
          </tbody>
        </table>
      </div>
    </section>
  )
}
