import { useQuery } from '@tanstack/react-query'
import { useState } from 'react'
import { Link } from 'react-router'
import { fetchCalendarEvents, fetchNewsImpact, fetchNewsOutlook } from '../api/autopilotApi'
import type {
  ImpactLevel,
  MarketImpact,
  NewsImpact,
  NewsOutlook,
  PastRelease,
} from '../api/autopilotTypes'
import { useNow } from '../hooks/useNow'
import { useSharedLivePrices } from '../hooks/useSharedLivePrices'
import { assetName } from '../lib/decisions'
import { formatWhen } from '../lib/format'
import { CALENDAR_ATTRIBUTION, timeUntil } from '../lib/news'
import {
  groupNews,
  LEVEL_BADGE,
  moveText,
  releaseRows,
  timesNormal,
  type NewsGroup,
} from '../lib/newsImpact'
import { NewsMoveCard } from './NewsMoveCard'
import { NewsSides } from './NewsSides'
import { SectionHeader } from './SectionHeader'

/** Past releases shown before "Show all". */
const RECENT = 8

/** Gives the price now of a market, or null while it is unknown. */
type PriceOf = (symbol: string) => number | null

/**
 * Autopilot › News (/autopilot/news, ADR-0167): what comes out this week, how far the same news
 * moved bitcoin and gold in the last three years, and which news moves them at all. Past moves are
 * shown in points at today's price.
 */
export function NewsPart() {
  const now = useNow(30_000)
  const { book } = useSharedLivePrices()
  const events = useQuery({
    queryKey: ['calendar', 'events', 14],
    queryFn: () => fetchCalendarEvents(14),
    refetchInterval: 10 * 60_000,
  })
  // Ships with the app, so one read is enough.
  const impact = useQuery({
    queryKey: ['calendar', 'impact'],
    queryFn: fetchNewsImpact,
    staleTime: Infinity,
  })
  const outlook = useQuery({
    queryKey: ['calendar', 'outlook'],
    queryFn: fetchNewsOutlook,
    refetchInterval: 10 * 60_000,
  })
  const priceOf: PriceOf = (symbol) => Number(book[symbol]?.ticker?.lastPrice) || null
  const groups = groupNews(events.data ?? [], now)
  const past = new Map(impact.data?.map((k) => [k.kind, k]))
  return (
    <>
      <section aria-label="Coming news" className="surface space-y-3 p-5">
        <SectionHeader
          icon="clock"
          title="Coming news"
          subtitle="How far the same news moved prices since 2024, at today’s price"
        />
        {events.isPending && <p className="text-sm text-slate-400">Loading…</p>}
        {events.error && <p className="text-sm text-rose-300">Could not load the calendar.</p>}
        {events.isSuccess && groups.length === 0 && (
          <p className="text-sm text-slate-400">
            Nothing more this week. Next week’s news appears when Forex Factory publishes it, at the
            weekend.
          </p>
        )}
        <ul className="divide-y divide-slate-800">
          {groups.map((g) => (
            <NewsRow
              key={g.key}
              group={g}
              past={g.kind ? past.get(g.kind) : undefined}
              outlook={outlook.data?.find((o) => o.kind === g.kind && o.time === g.time)}
              priceOf={priceOf}
              now={now}
            />
          ))}
        </ul>
        <p className="text-xs text-slate-400">
          “Usually” is where the price stood 15 minutes after past releases, 2007 to 2025 for gold
          and 2017 to 2025 for bitcoin. Before the result is out, nobody knows which side it lands.{' '}
          <a
            href={CALENDAR_ATTRIBUTION.url}
            target="_blank"
            rel="noopener noreferrer"
            className="text-sky-300 hover:underline"
          >
            {CALENDAR_ATTRIBUTION.text}
          </a>{' '}
          ·{' '}
          <Link to="/settings/discipline" className="text-sky-300 hover:underline">
            Add news yourself
          </Link>
        </p>
      </section>
      <NewsMoveCard now={now} />
      <section aria-label="Which news moves prices" className="surface space-y-3 p-5">
        <SectionHeader
          icon="pulse"
          title="Which news moves prices"
          subtitle="Usual furthest move in the first hour, January 2024 to December 2026"
        />
        {impact.error && <p className="text-sm text-rose-300">Could not load the past moves.</p>}
        {impact.data && <Ranking kinds={impact.data} priceOf={priceOf} />}
      </section>
    </>
  )
}

/** One coming release: when, what, whether trading pauses, and what it did before. */
function NewsRow({
  group: g,
  past,
  outlook,
  priceOf,
  now,
}: {
  group: NewsGroup
  past: NewsImpact | undefined
  outlook: NewsOutlook | undefined
  priceOf: PriceOf
  now: number
}) {
  return (
    <li className="space-y-2 py-4 first:pt-1">
      <div className="flex flex-wrap items-center gap-x-3 gap-y-1">
        <h3 className="font-medium text-slate-100">{past?.label ?? g.titles[0]}</h3>
        {past && <LevelBadge level={past.level} />}
        <span className="text-sm text-slate-400 sm:ml-auto">
          {formatWhen(g.time, now)} · {timeUntil(g.time, now)}
        </span>
      </div>
      {past && <p className="text-xs text-slate-400">{g.titles.join(' · ')}</p>}
      {outlook && <NewsSides outlook={outlook} priceOf={priceOf} />}
      {past ? (
        <dl className="grid gap-3 sm:grid-cols-2">
          {past.markets.map((m) => (
            <MarketMove key={m.symbol} market={m} price={priceOf(m.symbol)} />
          ))}
        </dl>
      ) : (
        <p className="text-sm text-slate-400">No past moves measured for this news.</p>
      )}
      {g.pauses && (
        <p className="text-xs text-amber-200">
          New trades wait until it is over, except a news trade (below).
        </p>
      )}
      {past && <PastReleases past={past} priceOf={priceOf} now={now} />}
    </li>
  )
}

/** What a kind of news usually did to one market. */
function MarketMove({ market: m, price }: { market: MarketImpact; price: number | null }) {
  return (
    <div className="rounded-lg bg-slate-900/60 p-3">
      <dt className="text-xs text-slate-400">{assetName(m.symbol)}, first hour</dt>
      <dd className="mt-0.5 text-lg font-semibold text-slate-100 tabular-nums">
        {moveText(m.hour, price)}
      </dd>
      <dd className="text-xs text-slate-300">
        {timesNormal(m)}. One in five moved {moveText(m.strongHour, price)} or more.
      </dd>
      <dd className="text-xs text-slate-400">
        Higher an hour later {m.upAfterHour} of {m.count} times.
      </dd>
    </div>
  )
}

/** The past releases one by one, folded away until asked for. */
function PastReleases({ past, priceOf, now }: { past: NewsImpact; priceOf: PriceOf; now: number }) {
  const [all, setAll] = useState(false)
  const rows = releaseRows(past.releases)
  const symbols = past.markets.map((m) => m.symbol)
  return (
    <details className="text-sm">
      <summary className="cursor-pointer text-sky-300 hover:underline">Past releases</summary>
      <div className="mt-2 overflow-x-auto">
        <table className="w-full text-left text-sm tabular-nums">
          <thead className="text-xs text-slate-400">
            <tr>
              <th className="py-1 pr-4 font-medium">Released</th>
              {symbols.map((s) => (
                <th key={s} className="py-1 pr-4 font-medium">
                  {assetName(s)}
                </th>
              ))}
            </tr>
          </thead>
          <tbody>
            {(all ? rows : rows.slice(0, RECENT)).map((r) => (
              <tr key={r.time} className="border-t border-slate-800/60">
                <td className="py-1.5 pr-4 whitespace-nowrap text-slate-400">
                  {formatWhen(r.time, now)}
                </td>
                {symbols.map((s) => (
                  <td key={s} className="py-1.5 pr-4">
                    <PastMove move={r.moves[s]} price={priceOf(s)} />
                  </td>
                ))}
              </tr>
            ))}
          </tbody>
        </table>
      </div>
      <p className="mt-2 text-xs text-slate-400">
        Furthest move in the first hour at today’s price, then where the price stood after that
        hour.
        {!all && rows.length > RECENT && (
          <button
            type="button"
            onClick={() => setAll(true)}
            className="ml-2 text-sky-300 hover:underline"
          >
            Show all {rows.length}
          </button>
        )}
      </p>
    </details>
  )
}

/** One release in one market; gold has none on days it was closed. */
function PastMove({ move, price }: { move: PastRelease | undefined; price: number | null }) {
  if (!move) {
    return <span className="text-slate-500">Closed</span>
  }
  const up = move.end60 >= 0
  return (
    <>
      {moveText(move.max60, price)}{' '}
      <span className={`text-xs ${up ? 'text-emerald-300' : 'text-rose-300'}`}>
        {up ? 'then up' : 'then down'} {moveText(move.end60, price)}
      </span>
    </>
  )
}

/** Every measured kind, the biggest mover first. */
function Ranking({ kinds, priceOf }: { kinds: NewsImpact[]; priceOf: PriceOf }) {
  const symbols = kinds[0]?.markets.map((m) => m.symbol) ?? []
  return (
    <div className="overflow-x-auto">
      <table className="w-full text-left text-sm tabular-nums">
        <thead className="text-xs text-slate-400">
          <tr>
            <th className="py-1 pr-4 font-medium">News</th>
            {symbols.map((s) => (
              <th key={s} className="py-1 pr-4 font-medium">
                {assetName(s)}
              </th>
            ))}
            <th className="py-1 font-medium">Effect</th>
          </tr>
        </thead>
        <tbody>
          {kinds.map((k) => (
            <tr key={k.kind} className="border-t border-slate-800/60 align-top">
              <td className="py-2 pr-4 text-slate-200">{k.label}</td>
              {k.markets.map((m) => (
                <td key={m.symbol} className="py-2 pr-4">
                  {moveText(m.hour, priceOf(m.symbol))}
                  <span className="block text-xs text-slate-400">{timesNormal(m)}</span>
                </td>
              ))}
              <td className="py-2">
                <LevelBadge level={k.level} />
              </td>
            </tr>
          ))}
        </tbody>
      </table>
      <p className="mt-2 text-xs text-slate-400">
        “Short jump” means a quick move in the first 15 minutes, then an almost normal hour.
      </p>
    </div>
  )
}

/** How much this kind of news moved prices, in two words. */
function LevelBadge({ level }: { level: ImpactLevel }) {
  const { label, className } = LEVEL_BADGE[level]
  return (
    <span className={`rounded-full px-2 py-0.5 text-xs whitespace-nowrap ${className}`}>
      {label}
    </span>
  )
}
