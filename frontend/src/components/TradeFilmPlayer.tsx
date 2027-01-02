import { useEffect, useMemo, useState } from 'react'
import type { FilmCandles, FilmStep } from '../api/tradeFilmTypes'
import {
  FILM_SPEEDS,
  filmBars,
  filmFrame,
  filmRange,
  nextStop,
  restOf,
  stepWords,
  type FilmedTrade,
  type FilmFrame,
  type FilmSpeed,
} from '../lib/tradeFilm'
import { moneyTone } from '../lib/money'
import { CandleChart } from './CandleChart'

/** A day counts as one film day in India. */
const ZONE = 'Asia/Kolkata'

/**
 * Plays a finished trade candle by candle (ADR-0206): the chart grows, the stop moves when it was
 * moved, and beside it stands what the app thought and did at that moment. It opens on the last
 * frame, the whole trade, so the page is useful without pressing Play.
 *
 * @param film candles and where the film starts
 * @param steps what was thought and done, oldest first
 * @param trade the trade's prices
 * @param title name of the market
 * @param tickSize smallest price step, for the axis
 * @param digits decimals of the points shown
 */
export function TradeFilmPlayer({
  film,
  steps,
  trade,
  title,
  tickSize,
  digits = 0,
}: {
  film: FilmCandles
  steps: readonly FilmStep[]
  trade: FilmedTrade
  title: string
  tickSize?: string
  digits?: number
}) {
  const bars = useMemo(() => filmBars(film), [film])
  const { first, last } = useMemo(() => filmRange(film), [film])
  const [position, setPosition] = useState(last)
  const [playing, setPlaying] = useState(false)
  const [speed, setSpeed] = useState<FilmSpeed>(5)
  const frame = useMemo(
    () => filmFrame(film, bars, steps, trade, position),
    [film, bars, steps, trade, position],
  )
  const before = useMemo(
    () => (position > first ? filmFrame(film, bars, steps, trade, position - 1).steps.length : 0),
    [film, bars, steps, trade, position, first],
  )
  const running = playing && position < last
  const rest = restOf(before, frame.steps.length, speed)

  useEffect(() => {
    if (!running) return
    const id = window.setTimeout(() => setPosition((p) => Math.min(last, p + 1)), rest)
    return () => window.clearTimeout(id)
  }, [running, position, rest, last])

  /** Plays on, or from the start once the film has ended. */
  function play() {
    if (position >= last) setPosition(first)
    setPlaying(true)
  }
  const next = nextStop(film, steps, position)
  const days = trade.closedAt - Date.parse(film.from) / 1000 > 86_400

  return (
    <div className="grid gap-4 lg:grid-cols-[minmax(0,1fr)_22rem]">
      <div className="min-w-0 space-y-3">
        <Live frame={frame} digits={digits} days={days} />
        <CandleChart
          bars={frame.bars}
          levels={frame.levels}
          markers={frame.markers}
          zone={frame.zone}
          tickSize={tickSize}
          title={`${title} · ${sizeName(film.candleSeconds)}`}
          resetKey={film.from}
          visibleBars={Math.min(180, bars.length)}
          showVolume={false}
          heightClass="h-[24rem]"
        />
        <div className="flex flex-wrap items-center gap-3">
          <button
            type="button"
            className="w-28 rounded-md bg-sky-600 px-3 py-1.5 text-sm font-medium text-white hover:bg-sky-500"
            onClick={running ? () => setPlaying(false) : play}
          >
            {running ? 'Pause' : position >= last ? 'Play it back' : 'Play'}
          </button>
          <div role="group" aria-label="Speed" className="segments">
            {FILM_SPEEDS.map((s, i) => (
              <button key={s} type="button" aria-pressed={speed === s} onClick={() => setSpeed(s)}>
                {['Slow', 'Normal', 'Fast'][i]}
              </button>
            ))}
          </div>
          <button
            type="button"
            disabled={next == null}
            onClick={() => {
              setPlaying(false)
              if (next != null) setPosition(next)
            }}
            className="rounded-md border border-slate-700 px-3 py-1.5 text-sm text-slate-200 hover:bg-slate-800 disabled:opacity-40"
          >
            Next step
          </button>
          {position < last && (
            <button
              type="button"
              onClick={() => {
                setPlaying(false)
                setPosition(last)
              }}
              className="text-sm text-sky-300 hover:underline"
            >
              Show all
            </button>
          )}
          <input
            type="range"
            aria-label="Place in the film"
            min={first}
            max={last}
            value={position}
            onChange={(e) => {
              setPlaying(false)
              setPosition(Number(e.target.value))
            }}
            className="w-full accent-sky-500"
          />
        </div>
        {film.note && <p className="text-xs text-slate-400">{film.note}</p>}
      </div>
      <Thoughts frame={frame} trade={trade} days={days} />
    </div>
  )
}

/** Where the trade stands at this candle. */
function Live({ frame: f, digits, days }: { frame: FilmFrame; digits: number; days: boolean }) {
  const points = (n: number) =>
    Math.abs(n).toLocaleString('en-US', {
      minimumFractionDigits: digits,
      maximumFractionDigits: digits,
    })
  return (
    <p
      aria-label="Where the trade stands"
      className="flex flex-wrap items-baseline gap-x-4 gap-y-1 text-sm text-slate-400 tabular-nums"
    >
      <span className="text-slate-200">{timeText(f.clock, days)}</span>
      {f.phase === 'BEFORE' && <span>Not in the trade yet</span>}
      {f.points != null && (
        <span className={`text-lg font-semibold ${moneyTone(f.points)}`}>
          {f.points < 0 ? '−' : '+'}
          {points(f.points)} points{f.phase === 'ENDED' && ' at the exit'}
        </span>
      )}
      {f.toTarget != null && (
        <span>
          {points(f.toTarget)} to the{' '}
          {f.levels.filter((l) => l.kind === 'target').length > 1 ? 'next target' : 'target'}
        </span>
      )}
      {f.toStop != null && <span>{points(f.toStop)} to the stop</span>}
    </p>
  )
}

/** What the app thought and did so far, newest first, so the current thought is always on top. */
function Thoughts({ frame, trade, days }: { frame: FilmFrame; trade: FilmedTrade; days: boolean }) {
  return (
    <aside aria-label="What the app was thinking" className="min-w-0">
      <h2 className="card-title">What the app was thinking</h2>
      {frame.steps.length === 0 ? (
        <p className="mt-2 text-sm text-slate-400">Nothing yet.</p>
      ) : (
        <ol className="mt-2 max-h-[30rem] space-y-3 overflow-y-auto pr-1 text-sm">
          {frame.steps.toReversed().map((s, i) => {
            const words = stepWords(s, trade.buy, trade.openedAt)
            return (
              <li
                key={frame.steps.length - i}
                className={`border-l-2 pl-3 ${words.thought ? 'border-sky-500/60' : 'border-slate-700'} ${i === 0 ? '' : 'opacity-75'}`}
              >
                <p className="text-slate-200">
                  <span className="text-xs text-slate-400 tabular-nums">
                    {timeText(Date.parse(s.at) / 1000, days)}
                  </span>{' '}
                  <span className={words.thought ? 'font-medium' : ''}>{words.title}</span>
                </p>
                {words.text && (
                  <p className="text-xs leading-relaxed text-slate-400">{words.text}</p>
                )}
              </li>
            )
          })}
        </ol>
      )}
    </aside>
  )
}

/** A moment in India time, with its day when the film lasts longer than one. */
function timeText(seconds: number, day: boolean): string {
  return new Date(seconds * 1000).toLocaleString('en-GB', {
    timeZone: ZONE,
    hour: '2-digit',
    minute: '2-digit',
    ...(day && { day: 'numeric', month: 'short' }),
  })
}

/** Length of a candle in words. */
function sizeName(seconds: number): string {
  if (seconds >= 86_400) return '1 day candles'
  return seconds >= 3600 ? `${seconds / 3600} hour candles` : `${seconds / 60} minute candles`
}
