import { useQuery } from '@tanstack/react-query'
import { fetchIndexes, INDEXES_KEY } from '../api/indexesApi'
import type { Indexes, IndexMarket, IndexSuggestion } from '../api/indexesTypes'
import { SideBadge } from '../components/SideBadge'
import { WorkspaceTitle } from '../components/Workspace'
import { formatWhen } from '../lib/format'
import {
  indexPrice,
  openPoints,
  paperRecord,
  rupees,
  signedIndexPoints,
  signedRupees,
  tradingDay,
} from '../lib/indexes'
import { moneyTone } from '../lib/money'

/**
 * Nifty and Sensex (/indexes, ADR-0195): suggested trades with entry, stop-loss and target, followed
 * on paper. There is no order button on purpose: nothing here reaches a broker.
 */
export function IndexesPage() {
  const indexes = useQuery({
    queryKey: INDEXES_KEY,
    queryFn: fetchIndexes,
    refetchInterval: 60_000,
  })
  return (
    <div className="max-w-5xl space-y-5">
      <WorkspaceTitle area="Nifty & Sensex" title="Suggested trades" />
      <p className="text-sm text-slate-400">
        Followed on paper. No order is placed and no money is used.
      </p>
      {indexes.isPending && <p className="text-slate-400">Loading…</p>}
      {indexes.error && !indexes.data && (
        <p role="alert" className="text-rose-300">
          Could not load the suggestions. Reload the page to try again.
        </p>
      )}
      {indexes.data && <Content indexes={indexes.data} />}
    </div>
  )
}

/** The cards, the record and the explanations. */
function Content({ indexes }: { indexes: Indexes }) {
  const { markets, suggestions } = indexes
  const live = suggestions.filter((s) => s.state === 'WAITING' || s.state === 'RUNNING')
  const sameWay = live.length > 1 && live.every((s) => s.side === live[0].side)
  return (
    <>
      {!indexes.enabled && (
        <p className="rounded-lg bg-amber-500/10 p-3 text-sm text-amber-200">
          Suggestions are switched off in the app&rsquo;s configuration.
        </p>
      )}
      {sameWay && (
        <p className="rounded-lg bg-amber-500/10 p-3 text-sm text-amber-200">
          Nifty and Sensex move almost together, so these are one bet. Take one of them, not both.
        </p>
      )}
      <div className="grid gap-4 md:grid-cols-2">
        {markets.map((m) => (
          <MarketCard key={m.key} market={m} suggestion={live.find((s) => s.market === m.key)} />
        ))}
      </div>
      <Record markets={markets} suggestions={suggestions} />
      <section aria-label="How it works" className="surface space-y-3 p-5 text-sm text-slate-400">
        <details>
          <summary className="cursor-pointer text-slate-200">When does it suggest a trade?</summary>
          <p className="mt-2">
            When a day closes beyond the highest or lowest price of the 5 days before it, and on the
            same side of its 50-day average. The trade starts when the market next opens. The stop
            is one usual day&rsquo;s move away and the target twice that. Expect about two
            suggestions a month for each index, held for about a week. A fixed rule decides; the AI
            is not asked, so it costs nothing.
          </p>
        </details>
        <details>
          <summary className="cursor-pointer text-slate-200">Did it work on past prices?</summary>
          <p className="mt-2">
            Barely. Over 19 years it won 39 in 100 trades and made about 7% of the amount risked per
            trade after costs, too little to tell from luck. Since 2024 it lost on Nifty and made a
            little on Sensex. Up to 11 losses came in a row. That is why it runs on paper first:
            judge it after 30 ended trades or more.
          </p>
        </details>
        <details>
          <summary className="cursor-pointer text-slate-200">
            What would I trade with real money?
          </summary>
          <p className="mt-2">
            The index itself cannot be bought. The rupee amounts here are for one lot of this
            month&rsquo;s futures. Futures trade a little above or below the index, so use the
            distances in points, not the prices. Futures can lose more than the money set aside for
            them, and the price can open beyond the stop.
          </p>
        </details>
      </section>
    </>
  )
}

/** One index: its price, and the suggestion that is on or the prices it waits for. */
function MarketCard({
  market,
  suggestion,
}: {
  market: IndexMarket
  suggestion: IndexSuggestion | undefined
}) {
  return (
    <section aria-label={market.name} className="surface space-y-3 p-5">
      <div className="flex flex-wrap items-baseline justify-between gap-2">
        <h2 className="text-lg font-semibold">{market.name}</h2>
        <p className="tabular-nums">{indexPrice(market.last)}</p>
      </div>
      {suggestion ? (
        <LiveSuggestion suggestion={suggestion} last={market.last} />
      ) : (
        <div className="space-y-1 text-sm">
          <p>No trade now.</p>
          {market.buyAbove != null && market.sellBelow != null && (
            <p className="tabular-nums text-slate-300">
              Buy if a day closes above {indexPrice(market.buyAbove)} · Sell if it closes below{' '}
              {indexPrice(market.sellBelow)}
            </p>
          )}
          <p className="text-slate-400">{market.note}</p>
        </div>
      )}
      {market.lastDay && market.checkedAt && (
        <p className="text-xs text-slate-500">
          Price of {tradingDay(market.lastDay)}, read {formatWhen(market.checkedAt)}
        </p>
      )}
    </section>
  )
}

/** A suggestion that waits for the open or is running, with what one lot risks and may win. */
function LiveSuggestion({
  suggestion: s,
  last,
}: {
  suggestion: IndexSuggestion
  last: number | null
}) {
  const now = openPoints(s, last)
  const waiting = s.state === 'WAITING'
  return (
    <div className="space-y-3 text-sm">
      <p className="flex flex-wrap items-center gap-2">
        <SideBadge sell={s.side === 'SELL'} />
        {waiting
          ? 'Starts when the market next opens'
          : `Running since ${s.entryDay ? tradingDay(s.entryDay) : 'today'}`}
        {now != null && (
          <span className={`font-semibold tabular-nums ${moneyTone(now)}`}>
            {signedIndexPoints(now)} points
          </span>
        )}
      </p>
      <dl className="grid grid-cols-3 gap-3 tabular-nums">
        <Level label="Entry" value={waiting ? 'Next open' : indexPrice(s.entry)} />
        <Level
          label="Stop-loss"
          value={waiting ? `${indexPrice(s.stopPoints)} points away` : indexPrice(s.stop)}
          note={`Risk ${rupees(s.stopPoints * s.lotSize)}`}
        />
        <Level
          label="Target"
          value={waiting ? `${indexPrice(s.targetPoints)} points away` : indexPrice(s.target)}
          note={`Win ${rupees(s.targetPoints * s.lotSize)}`}
        />
      </dl>
      <p className="text-xs text-slate-400">
        Rupees for one futures lot ({s.lotSize} units), before charges.
      </p>
    </div>
  )
}

/** One price of a suggestion. */
function Level({ label, value, note }: { label: string; value: string; note?: string }) {
  return (
    <div>
      <dt className="text-xs text-slate-400">{label}</dt>
      <dd className="font-semibold text-slate-100">{value}</dd>
      {note && <dd className="text-xs text-slate-400">{note}</dd>}
    </div>
  )
}

/** The paper record: one line with the sum, then every ended suggestion, newest first. */
function Record({
  markets,
  suggestions,
}: {
  markets: IndexMarket[]
  suggestions: IndexSuggestion[]
}) {
  const record = paperRecord(suggestions)
  const nameOf = (key: string) => markets.find((m) => m.key === key)?.name ?? key
  return (
    <section aria-label="Paper results" className="surface p-5">
      <h2 className="text-lg font-semibold">Paper results</h2>
      {!record && <p className="mt-2 text-sm text-slate-400">No suggestion has ended yet.</p>}
      {record && (
        <>
          <p className="mt-2 text-sm">
            {record.won} of {record.ended} won,{' '}
            <span className={`font-semibold ${moneyTone(record.rupees)}`}>
              {signedRupees(record.rupees)}
            </span>{' '}
            with one futures lot each, after estimated costs.
          </p>
          <div className="mt-3 overflow-x-auto">
            <table className="w-full text-sm tabular-nums">
              <thead className="text-left text-xs text-slate-400">
                <tr>
                  <th className="py-1 pr-3 font-normal">Ended</th>
                  <th className="py-1 pr-3 font-normal">Trade</th>
                  <th className="py-1 pr-3 text-right font-normal">Entry and exit</th>
                  <th className="py-1 pr-3 text-right font-normal">Points</th>
                  <th className="py-1 text-right font-normal">One lot</th>
                </tr>
              </thead>
              <tbody>
                {suggestions.map(
                  (s) =>
                    s.netPoints != null && (
                      <tr key={s.id} className="border-t border-slate-800">
                        <td className="py-2 pr-3 whitespace-nowrap">
                          {s.exitDay && tradingDay(s.exitDay)}
                        </td>
                        <td className="py-2 pr-3 whitespace-nowrap">
                          <SideBadge sell={s.side === 'SELL'} /> {nameOf(s.market)}
                        </td>
                        <td className="py-2 pr-3 text-right whitespace-nowrap">
                          {indexPrice(s.entry)} → {indexPrice(s.exit)}
                        </td>
                        <td className={`py-2 pr-3 text-right ${moneyTone(s.netPoints)}`}>
                          {signedIndexPoints(s.netPoints)}
                        </td>
                        <td className={`py-2 text-right ${moneyTone(s.netPoints)}`}>
                          {signedRupees(s.netPoints * s.lotSize)}
                        </td>
                      </tr>
                    ),
                )}
              </tbody>
            </table>
          </div>
        </>
      )}
    </section>
  )
}
