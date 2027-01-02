import type { ReactNode } from 'react'
import { optionName, type DayPosition, type LegNow } from '../../lib/dayDesk'
import { clockText, seconds } from '../../lib/dayReplay'
import { premium, signedPct } from '../../lib/indexes'
import { moneyTone } from '../../lib/money'
import { dayLabel, dayMoney, dayPrice, END_LABELS } from '../../lib/pastDay'
import { TradeTypeBadge } from '../TradeTypeBadge'
import { PriceLine } from './PriceLine'

/** What every list and row needs to know about the day. */
interface DayFacts {
  /** Name of the market, for example "Nifty 50". */
  market: string
  zone: string
  closes: number
  currency: 'USD' | 'INR'
  /** Hides dates that would give a hidden day away (ADR-0203). */
  hideDates?: boolean
}

/** An expiry as brokers write it, for example "5 Jan". */
function shortDay(iso: string): string {
  return new Date(`${iso}T00:00:00Z`).toLocaleDateString('en-GB', {
    day: 'numeric',
    month: 'short',
    timeZone: 'UTC',
  })
}

/** Identifies a trade of a day; two can start in the same minute. */
export function tradeKey(p: DayPosition): string {
  return `${p.trade.openedAt}-${p.trade.type}-${p.trade.strategy}`
}

/**
 * Open and closed trades at the clock's time, as a broker's positions page shows them (ADR-0213).
 *
 * @param positions the trades opened so far, oldest first
 * @param selected key of the trade drawn on the chart
 * @param onSelect draws a trade on the chart
 */
export function Positions({
  positions,
  selected,
  onSelect,
  over,
  ...day
}: DayFacts & {
  positions: readonly DayPosition[]
  selected: string | null
  onSelect: (key: string) => void
  over: boolean
}) {
  const newest = positions.toReversed()
  const open = newest.filter((p) => p.open)
  const closed = newest.filter((p) => !p.open)
  const options = positions.some((p) => p.legs.length > 0)
  const list = (rows: DayPosition[]) =>
    rows.map((p) => (
      <Position
        key={tradeKey(p)}
        position={p}
        selected={tradeKey(p) === selected}
        onSelect={() => onSelect(tradeKey(p))}
        {...day}
      />
    ))
  return (
    <div className="space-y-4">
      <List
        title="Open trades"
        count={open.length}
        empty="No open trade right now."
        note={
          options
            ? 'Option prices are estimated. Results are after charges.'
            : 'Running results are before charges.'
        }
      >
        {list(open)}
      </List>
      <List
        title="Closed trades"
        count={closed.length}
        empty={over ? 'No trade on this day.' : 'No trade has ended yet.'}
      >
        {list(closed)}
      </List>
    </div>
  )
}

/** One list with its heading. */
function List({
  title,
  count,
  empty,
  note,
  children,
}: {
  title: string
  count: number
  empty: string
  /** How to read the numbers, shown only with trades. */
  note?: string
  children: ReactNode
}) {
  return (
    <section aria-label={title} className="surface p-4">
      <h2 className="card-title">
        {title} <span className="font-normal text-slate-400">({count})</span>
      </h2>
      {count === 0 ? (
        <p className="mt-2 text-sm text-slate-400">{empty}</p>
      ) : (
        <>
          {note && <p className="text-xs text-slate-400">{note}</p>}
          <ul className="mt-1 divide-y divide-slate-800">{children}</ul>
        </>
      )}
    </section>
  )
}

/** One trade: its money, every option in it, and on request the reason and the plan. */
function Position({
  position: p,
  selected,
  onSelect,
  market,
  zone,
  closes,
  currency,
  hideDates = false,
}: DayFacts & { position: DayPosition; selected: boolean; onSelect: () => void }) {
  const t = p.trade
  const later = t.closedAt != null && seconds(t.closedAt) > closes
  return (
    <li className={`-mx-2 rounded-lg px-2 py-3 ${selected ? 'bg-slate-800/50' : ''}`}>
      <div className="flex items-start justify-between gap-3">
        <div className="flex min-w-0 flex-wrap items-center gap-x-2 gap-y-1 text-xs text-slate-400">
          <TradeTypeBadge type={t.type} />
          <span>{t.strategy}</span>
          <span className="tabular-nums">
            {clockText(seconds(t.openedAt), zone)}
            {!p.open && t.closedAt && !later && ` to ${clockText(seconds(t.closedAt), zone)}`}
          </span>
          {!p.open && (
            <span>
              {END_LABELS[t.ended]}
              {later && t.closedAt && ` on ${dayLabel(t.closedAt.slice(0, 10))}`}
            </span>
          )}
        </div>
        <span className={`shrink-0 text-base font-semibold tabular-nums ${moneyTone(p.money)}`}>
          {p.money == null ? '–' : dayMoney(p.money, currency)}
        </span>
      </div>
      <div className="mt-2 space-y-2">
        {p.legs.length > 0 ? (
          p.legs.map((l) => (
            <Leg
              key={`${l.leg.strike}-${l.leg.kind}`}
              leg={l}
              units={t.options?.units ?? 0}
              open={p.open}
              hideDates={hideDates}
            />
          ))
        ) : (
          <p className="text-sm text-slate-200 tabular-nums">
            <Side side={t.side} /> {market} at {dayPrice(t.entry)}
            {!p.open && t.exit != null && `, closed at ${dayPrice(t.exit)}`}
          </p>
        )}
      </div>
      <div className="mt-2 flex flex-wrap items-center gap-x-4 gap-y-1 text-xs text-slate-400 tabular-nums">
        {p.legs.length > 0 && (
          <span>
            {market} {t.side === 'BUY' ? 'should rise' : 'should fall'} from {dayPrice(t.entry)}
          </span>
        )}
        {t.stop != null && <span>Stop {dayPrice(t.stop)}</span>}
        {t.target != null && <span>Target {dayPrice(t.target)}</span>}
        <button
          type="button"
          aria-pressed={selected}
          onClick={onSelect}
          className="text-sky-300 hover:underline aria-pressed:text-slate-400"
        >
          {selected ? 'On the chart' : 'Show on chart'}
        </button>
      </div>
      <details className="mt-1 text-xs text-slate-400">
        <summary className="cursor-pointer hover:text-slate-200">Why this trade</summary>
        <p className="mt-1 leading-snug text-slate-300">{t.reason}</p>
      </details>
    </li>
  )
}

/** One option: what was paid or got, what it costs now, and how it moved. */
function Leg({
  leg: l,
  units,
  open,
  hideDates,
}: {
  leg: LegNow
  units: number
  open: boolean
  hideDates: boolean
}) {
  const tone = l.helps == null ? 'text-slate-300' : l.helps ? 'text-emerald-300' : 'text-rose-300'
  return (
    <div className="grid grid-cols-[minmax(0,1fr)_auto] items-center gap-x-4 tabular-nums sm:grid-cols-[minmax(0,1fr)_7rem_11rem]">
      <div className="min-w-0">
        <p className="text-sm font-medium text-slate-100">
          <Side side={l.leg.side} /> {optionName(l.leg)}
          {!hideDates && (
            <span className="ml-1.5 text-xs font-normal text-slate-400">
              {shortDay(l.leg.expiry)}
            </span>
          )}
        </p>
        <p className="text-xs text-slate-400">
          {units} units at {premium(l.leg.entry)}
        </p>
      </div>
      <PriceLine
        prices={l.prices}
        base={l.leg.entry}
        tone={tone}
        label={`Price of ${optionName(l.leg)} since the start`}
        className="hidden h-8 w-28 sm:block"
      />
      <div className="text-right">
        <p className="text-sm font-medium text-slate-100">
          {premium(l.now)} <span className={`text-xs ${tone}`}>{signedPct(l.changePct)}</span>
        </p>
        <p className="text-xs text-slate-400" title="Lowest and highest price during the trade">
          {open ? 'Now' : 'At the end'} · {l.low.toFixed(1)}–{l.high.toFixed(1)}
        </p>
      </div>
    </div>
  )
}

/** "Bought" or "Sold". */
function Side({ side }: { side: 'BUY' | 'SELL' }) {
  return (
    <span
      className={`mr-1 rounded px-1.5 py-0.5 text-xs font-semibold ${
        side === 'BUY' ? 'bg-sky-500/15 text-sky-200' : 'bg-amber-500/15 text-amber-200'
      }`}
    >
      {side === 'BUY' ? 'Bought' : 'Sold'}
    </span>
  )
}
