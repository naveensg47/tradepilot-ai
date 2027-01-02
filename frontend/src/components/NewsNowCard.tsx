import { useQuery } from '@tanstack/react-query'
import { Link } from 'react-router'
import { fetchCalendarEvents } from '../api/autopilotApi'
import type { CalendarEvent } from '../api/autopilotTypes'
import {
  fetchClosedNews,
  type NewsStory,
  type ShutMarket,
  type WorldMarket,
} from '../api/closedNewsApi'
import { formatAge, formatWhen } from '../lib/format'
import { timeUntil } from '../lib/news'

/** News due within this time is listed. */
const SOON_MS = 2 * 3_600_000

/** Names of the markets that keep trading. */
const WORLD: Readonly<Record<WorldMarket, string>> = {
  US_SHARES: 'US share futures',
  OIL: 'Oil',
  GOLD_TOKEN: 'Gold token',
  BITCOIN: 'Bitcoin',
}

/**
 * "News now" on both Homes (ADR-0212): scheduled news of the next 2 hours, the big stories many
 * publishers write about, and for a shut market what they did elsewhere and where it may open.
 *
 * @param markets keys of the markets this account trades
 * @param now the time now in milliseconds
 * @param calendarLink page with the whole calendar, when this account has one
 */
export function NewsNowCard({
  markets,
  now,
  calendarLink,
}: {
  markets: readonly string[]
  now: number
  calendarLink?: string
}) {
  const events = useQuery({
    queryKey: ['calendar', 'events', 14],
    queryFn: () => fetchCalendarEvents(14),
    refetchInterval: 10 * 60_000,
  })
  const closed = useQuery({
    queryKey: ['closed-news', ...markets],
    queryFn: () => fetchClosedNews(markets),
    refetchInterval: 5 * 60_000,
  })
  return (
    <section aria-label="News now" className="surface home-panel space-y-3 p-4 text-sm">
      <div className="flex items-center justify-between gap-2">
        <h2 className="card-title">News now</h2>
        {calendarLink && (
          <Link to={calendarLink} className="text-sky-300 hover:underline">
            This week’s news →
          </Link>
        )}
      </div>
      {events.data ? (
        <Due events={events.data} now={now} />
      ) : (
        <p className="text-slate-400">
          {events.isError ? 'Could not load the calendar.' : 'Loading…'}
        </p>
      )}
      {closed.isError && !closed.data && (
        <p className="text-rose-300">Could not load the big stories.</p>
      )}
      {closed.data && (
        <>
          <Stories stories={closed.data.stories} since={closed.data.since} now={now} />
          {closed.data.shut.map((s) => (
            <Shut key={s.market.key} shut={s} now={now} />
          ))}
        </>
      )}
    </section>
  )
}

/** US news due in the next 2 hours, or the next one after that. */
function Due({ events, now }: { events: readonly CalendarEvent[]; now: number }) {
  const coming = events
    .filter((e) => Date.parse(e.eventTime) > now)
    .sort((a, b) => Date.parse(a.eventTime) - Date.parse(b.eventTime))
  const soon = coming.filter((e) => Date.parse(e.eventTime) - now <= SOON_MS)
  if (soon.length === 0) {
    return (
      <p className="text-slate-300">
        No US news due in the next 2 hours.
        {coming[0] && ` Next: ${coming[0].title}, ${formatWhen(coming[0].eventTime, now)}.`}
      </p>
    )
  }
  return (
    <ul aria-label="Due in the next 2 hours" className="space-y-1">
      {soon.map((e) => (
        <li key={e.id} className="flex flex-wrap items-baseline gap-x-2">
          <span className="font-medium text-slate-100">{e.title}</span>
          <span className="text-amber-200 tabular-nums">{timeUntil(e.eventTime, now)}</span>
          {e.impact === 'HIGH' && (
            <span className="text-xs text-slate-400">moves prices a lot</span>
          )}
        </li>
      ))}
    </ul>
  )
}

/** The big stories with a link to read more. */
function Stories({
  stories,
  since,
  now,
}: {
  stories: readonly NewsStory[]
  since: string
  now: number
}) {
  if (stories.length === 0) {
    return <p className="text-slate-400">No big story since {formatWhen(since, now)}.</p>
  }
  return (
    <ul aria-label="Big stories" className="space-y-1">
      {stories.map(({ topic, headline: h, publishers }) => (
        <li key={topic}>
          {h.url?.startsWith('https://') ? (
            <a
              href={h.url}
              target="_blank"
              rel="noopener noreferrer"
              className="font-medium text-slate-100 hover:underline"
            >
              {h.title}
            </a>
          ) : (
            <span className="font-medium text-slate-100">{h.title}</span>
          )}{' '}
          <span className="text-xs text-slate-400">
            {h.source}, {formatAge(h.publishedAt, now)} · {publishers} publishers
          </span>
        </li>
      ))}
    </ul>
  )
}

/** One shut market: when it opens, the likely opening, and the moves behind it. */
function Shut({ shut: s, now }: { shut: ShutMarket; now: number }) {
  return (
    <div className="rounded-lg bg-slate-900/60 p-3">
      <p className="text-slate-100">
        <span className="font-medium">{s.market.name}</span>
        <span className="text-slate-400"> opens {formatWhen(s.market.opensAt, now)}</span>
      </p>
      <Opening shut={s} now={now} />
      {s.moves.length > 0 && (
        <p className="mt-1 text-xs text-slate-400 tabular-nums">
          Since it closed:{' '}
          {s.moves
            .map((m) => `${WORLD[m.market]} ${signed(m.percent)}${m.trading ? '' : ' (shut now)'}`)
            .join(' · ')}
        </p>
      )}
    </div>
  )
}

/** The likely opening, when one can be named. */
function Opening({ shut: { opening: o, clearerAt }, now }: { shut: ShutMarket; now: number }) {
  if (o === null) {
    return clearerAt ? (
      <p className="text-slate-300">
        Too early to say where. US share futures start {formatWhen(clearerAt, now)} and usually show
        it.
      </p>
    ) : null
  }
  if (o.side === 'UNCLEAR') {
    return <p className="text-slate-300">Likely to open near its last close.</p>
  }
  const lower = o.side === 'LOWER'
  return (
    <p className="text-slate-300">
      Likely to open{' '}
      <span className={`font-semibold ${lower ? 'text-rose-300' : 'text-emerald-300'}`}>
        {lower ? 'lower' : 'higher'}, about {Math.abs(o.percent).toFixed(1)}%
      </span>
      . The side was right {o.right} of {o.judged} times.
    </p>
  )
}

/** A percent with its sign. */
function signed(percent: number): string {
  return `${percent >= 0 ? '+' : '−'}${Math.abs(percent).toFixed(1)}%`
}
