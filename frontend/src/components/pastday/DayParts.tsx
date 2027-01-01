import { useEffect, useRef } from 'react'
import type { PastDayTrade } from '../../api/pastDayTypes'
import { clockText, seconds } from '../../lib/dayReplay'
import { moneyTone } from '../../lib/money'
import {
  dayLabel,
  dayMoney,
  dayPrice,
  END_LABELS,
  endKnown,
  TRADER_NAMES,
  type PastDayMoment,
  type PastDayScore,
  type Trader,
} from '../../lib/pastDay'
import { TradeTypeBadge } from '../TradeTypeBadge'

/** Titles of the trade lists. */
const TRADES_TITLES: Record<Trader, string> = {
  OWN: 'Your trades',
  RULES: 'Trades of your strategies',
  AI: 'The AI’s trades',
}

/** One trader's result so far. */
export function ScoreCard({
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
export function Trades({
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
      <h2 className="card-title">{TRADES_TITLES[who]}</h2>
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
export function Feed({ moments, zone }: { moments: readonly PastDayMoment[]; zone: string }) {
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
