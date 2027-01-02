import { useQueries, useQuery, type UseQueryResult } from '@tanstack/react-query'
import { ApiError } from '../../api/http'
import { fetchHardDays, fetchPastDay } from '../../api/pastDayApi'
import type { HardDay, HardDays, PastDay, PastDayMarket } from '../../api/pastDayTypes'
import { clockText, seconds } from '../../lib/dayReplay'
import { dayDamage, inTurn, signedPct, yearLabel, type DayDamage } from '../../lib/hardDays'
import { moneyTone } from '../../lib/money'
import { dayMoney } from '../../lib/pastDay'

/**
 * The worst-day test (ADR-0204): the days a market moved most, and what the strategies would have
 * done to the account on each. Nothing here costs money.
 *
 * @param market the market
 * @param onWatch opens a day in the player
 */
export function HardestDays({
  market,
  onWatch,
}: {
  market: PastDayMarket
  onWatch: (day: string) => void
}) {
  const hard = useQuery({
    queryKey: ['past-day', market.key, 'hardest'],
    queryFn: () => fetchHardDays(market.key),
    staleTime: 3_600_000,
    retry: false,
  })
  const days = hard.data?.days ?? []
  const replays = useQueries({
    queries: days.map((d) => ({
      queryKey: ['past-day', market.key, d.day],
      queryFn: () => inTurn(() => fetchPastDay(market.key, d.day)),
      staleTime: 300_000,
      retry: false,
    })),
  })
  if (hard.error) {
    return (
      <p
        role="alert"
        className="rounded-lg border border-rose-500/40 bg-rose-500/10 p-4 text-sm text-rose-200"
      >
        {hard.error instanceof ApiError && hard.error.detail
          ? hard.error.detail
          : 'The hardest days could not be loaded. Try again in a minute.'}
      </p>
    )
  }
  if (!hard.data) {
    return (
      <p className="surface p-4 text-sm text-slate-400">
        Looking for the hardest days. The first time can take a minute.
      </p>
    )
  }
  const { stakes } = hard.data
  // Here a trade counts as a share of the account, so the player's fixed size would confuse.
  const notes = [...new Set(replays.flatMap((r) => r.data?.rules.notes ?? []))].filter(
    (n) => !n.startsWith('Every trade risks'),
  )
  return (
    <div className="space-y-4">
      <Summary market={market} days={days} stakes={stakes} replays={replays} />
      <ul aria-label="Hardest days" className="grid gap-3 md:grid-cols-2 xl:grid-cols-3">
        {days.map((d, i) => (
          <DayCard
            key={d.day}
            day={d}
            stakes={stakes}
            replay={replays[i]}
            onWatch={() => onWatch(d.day)}
          />
        ))}
      </ul>
      <ul className="list-disc space-y-1 pl-5 text-xs text-slate-400">
        {stakes && (
          <li>
            Every trade is counted at your full risk of {stakes.riskPct}% of the account, fees and
            slippage included. After a loss of {stakes.dailyLossPct}% in a day no new trade is
            counted, as in live trading.
          </li>
        )}
        {notes.map((n) => (
          <li key={n}>{n}</li>
        ))}
        <li>
          In a real crash orders can fill worse than here, or not at all for a while. Take these
          losses as the least to be ready for.
        </li>
      </ul>
    </div>
  )
}

/** What a replayed day did to the account. */
function damageOf(past: PastDay, stakes: HardDays['stakes']): DayDamage {
  return dayDamage(past.rules.trades, stakes, seconds(past.chart.closes))
}

/** A result as a share of the account, or in money where trades have a fixed size. */
function resultText(damage: DayDamage, currency: 'USD' | 'INR'): string {
  return damage.accountPct === null
    ? dayMoney(damage.money, currency)
    : signedPct(damage.accountPct)
}

/** The one line to remember: the worst of all replayed days. */
function Summary({
  market,
  days,
  stakes,
  replays,
}: {
  market: PastDayMarket
  days: readonly HardDay[]
  stakes: HardDays['stakes']
  replays: readonly UseQueryResult<PastDay>[]
}) {
  const waiting = replays.filter((r) => r.isPending).length
  const done = replays.flatMap((r, i) =>
    r.data ? [{ day: days[i], past: r.data, damage: damageOf(r.data, stakes) }] : [],
  )
  const worst = [...done].sort((a, b) => a.damage.money - b.damage.money)[0]
  return (
    <section aria-label="Worst result" className="surface p-4">
      <h2 className="text-xs text-slate-400">Your worst result on these days</h2>
      {worst && worst.damage.money < 0 ? (
        <p className="text-2xl font-semibold text-rose-300 tabular-nums">
          {resultText(worst.damage, worst.past.chart.currency)}{' '}
          <span className="text-sm font-normal text-slate-300">
            {stakes ? `of your account on ${market.name}, ` : `on ${market.name}, `}
            {yearLabel(worst.day.day)}
          </span>
        </p>
      ) : (
        <p className="text-sm text-slate-300">
          {waiting > 0 ? 'Not known yet.' : 'None of these days ended with a loss.'}
        </p>
      )}
      {waiting > 0 && (
        <p role="status" className="text-xs text-slate-400">
          Trading the days again, {waiting} to go. An old day can take up to half a minute.
        </p>
      )}
    </section>
  )
}

/** One hard day: how far the market moved and what the strategies made of it. */
function DayCard({
  day,
  stakes,
  replay,
  onWatch,
}: {
  day: HardDay
  stakes: HardDays['stakes']
  replay: UseQueryResult<PastDay> | undefined
  onWatch: () => void
}) {
  const past = replay?.data
  const damage = past && damageOf(past, stakes)
  return (
    <li className="flex flex-col gap-2 surface p-4">
      <div className="flex items-baseline justify-between gap-2">
        <h3 className="text-sm font-medium text-white">{yearLabel(day.day)}</h3>
        <span className={`text-sm tabular-nums ${moneyTone(day.movePct)}`}>
          {signedPct(day.movePct)}
        </span>
      </div>
      <p className="text-xs text-slate-400">
        {day.story && `${day.story} `}Prices swung {day.rangePct.toFixed(1)}% in the day.
      </p>
      <div className="mt-auto flex items-end justify-between gap-2">
        {past && damage ? (
          <div>
            <p className={`text-lg font-semibold tabular-nums ${moneyTone(damage.money)}`}>
              {damage.trades === 0 ? 'No trades' : resultText(damage, past.chart.currency)}
            </p>
            <p className="text-xs text-slate-400">
              {damage.trades > 0 && `${damage.trades} ${damage.trades === 1 ? 'trade' : 'trades'}`}
              {damage.stoppedAt !== null &&
                `, stopped by your daily limit at ${clockText(damage.stoppedAt, past.chart.zone)}`}
            </p>
          </div>
        ) : (
          <p className="text-xs text-slate-400">
            {replay?.error
              ? replay.error instanceof ApiError && replay.error.detail
                ? replay.error.detail
                : 'This day could not be replayed.'
              : 'Trading this day…'}
          </p>
        )}
        <button
          type="button"
          disabled={!past}
          onClick={onWatch}
          className="shrink-0 rounded-md border border-slate-700 px-3 py-1.5 text-sm text-slate-200 hover:bg-slate-800 disabled:opacity-40"
        >
          Watch it
        </button>
      </div>
    </li>
  )
}
