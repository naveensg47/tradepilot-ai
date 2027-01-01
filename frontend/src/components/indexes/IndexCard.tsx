import { Link } from 'react-router'
import type { IndexState } from '../../api/indexesTypes'
import { useIndexCandles } from '../../hooks/useIndexes'
import { formatWhen } from '../../lib/format'
import {
  dayRead,
  indexPrice,
  minutesLate,
  signedIndexPoints,
  signedPct,
  usualDayMove,
} from '../../lib/indexes'
import { moneyTone } from '../../lib/money'
import { DayTrace } from './DayTrace'

const TONES = { up: 'text-emerald-300', down: 'text-rose-300', '': 'text-slate-200' }

/**
 * One index on Home: price, the day so far, who leads, and how much of a usual day's move is
 * already used up.
 */
export function IndexCard({ state: s, now }: { state: IndexState; now: number }) {
  const candles = useIndexCandles(s.market, '5m')
  const late = minutesLate(s, now)
  const read = dayRead(s)
  const usual = usualDayMove(s.previousClose, s.vix)
  const range = s.dayHigh != null && s.dayLow != null ? s.dayHigh - s.dayLow : null
  return (
    <section aria-label={s.name} className="surface space-y-3 p-5 tabular-nums">
      <div className="flex flex-wrap items-baseline gap-x-3 gap-y-1">
        <h2 className="text-lg font-semibold">
          <Link to={`/zerodha/charts?market=${s.market}`} className="hover:text-sky-300">
            {s.name}
          </Link>
        </h2>
        <span className={`ml-auto text-xs ${late ? 'text-amber-300' : 'text-slate-400'}`}>
          {late ? `Price is ${late} min late` : s.at ? `Price of ${formatWhen(s.at, now)}` : ''}
        </span>
      </div>
      <p className="flex flex-wrap items-center gap-3">
        <strong className="quote-number">{indexPrice(s.last)}</strong>
        {s.changePoints != null && (
          <span className={`font-semibold ${moneyTone(s.changePoints)}`}>
            {signedIndexPoints(s.changePoints)} ({signedPct(s.changePct)})
          </span>
        )}
      </p>
      <Link
        to={`/zerodha/charts?market=${s.market}`}
        aria-label={`Open the ${s.name} chart`}
        className="block"
      >
        <DayTrace candles={candles.data?.candles ?? []} previousClose={s.previousClose} />
      </Link>
      <p className="text-sm">
        <span className={`font-semibold ${TONES[read.tone]}`}>
          {!s.open && s.last != null && 'At the close: '}
          {read.title}.
        </span>{' '}
        <span className="text-slate-400">{read.text}</span>
      </p>
      <dl className="quote-stats">
        <Stat label="Day’s range" value={`${indexPrice(s.dayLow)} – ${indexPrice(s.dayHigh)}`} />
        <Stat
          label="Day before"
          value={`${indexPrice(s.previousLow)} – ${indexPrice(s.previousHigh)}`}
        />
        <Stat
          label="Longer trend"
          value={s.last == null || s.average50 == null ? '–' : s.last > s.average50 ? 'Up' : 'Down'}
        />
      </dl>
      {usual != null && range != null && (
        <p className="text-xs text-slate-400">
          Moved {indexPrice(range)} points from low to high. Option prices expect about{' '}
          {indexPrice(usual)} points up or down in a day.
        </p>
      )}
    </section>
  )
}

/** One small number with its name. */
function Stat({ label, value }: { label: string; value: string }) {
  return (
    <div>
      <dt className="text-slate-400">{label}</dt>
      <dd>{value}</dd>
    </div>
  )
}
