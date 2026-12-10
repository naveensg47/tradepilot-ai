import type { MarketNews } from '../api/types'
import { formatAge } from '../lib/format'
import { MOOD_BAR_CLASS, MOOD_TONE_CLASS, NO_NEWS_TEXT, moodOf, timeUntil } from '../lib/news'

/** Props of {@link NewsPanel}. */
interface NewsPanelProps {
  news: MarketNews | null | undefined
  /** Panel heading; the decision view says "What the AI read". */
  title?: string
  /** Shows ages relative to now ("12 min ago"); off for a past decision, which shows times. */
  live?: boolean
  /** True while loading, so the empty text is not shown too early. */
  loading?: boolean
}

/**
 * News and mood around one instrument (Phase 3b, ADR-0028): big news coming up, the crypto Fear
 * and Greed Index and recent headlines. The AI gets exactly this at each candle close, as context:
 * the chart still decides the direction.
 */
export function NewsPanel({ news, title = 'News and mood', live = true, loading }: NewsPanelProps) {
  const events = news?.upcomingEvents ?? []
  const headlines = news?.headlines ?? []
  const fearGreed = news?.fearGreed ?? null
  const empty = !loading && events.length === 0 && headlines.length === 0 && !fearGreed

  return (
    <section
      aria-label={title}
      className="space-y-3 rounded-xl border border-slate-800 bg-slate-900/60 p-4"
    >
      <h2 className="text-sm font-medium text-slate-400">{title}</h2>

      {events.length > 0 && (
        <ul aria-label="Big news coming up" className="space-y-1">
          {events.map((e) => (
            <li
              key={`${e.title}-${e.eventTime}`}
              className="rounded-md border border-amber-700/60 bg-amber-950/30 px-3 py-2 text-sm"
            >
              <span className="font-medium text-amber-200">
                Big news {live ? timeUntil(e.eventTime) : 'coming'}:
              </span>{' '}
              {e.title}{' '}
              <span className="text-slate-400">({new Date(e.eventTime).toLocaleString()})</span>
              <p className="text-xs text-slate-400">
                Prices can jump. The autopilot opens no new trades around it (30 minutes before and
                after, unless you changed that).
              </p>
            </li>
          ))}
        </ul>
      )}

      {fearGreed && <Mood value={fearGreed.value} attribution={fearGreed} />}

      {headlines.length > 0 && (
        <ul aria-label="Recent headlines" className="divide-y divide-slate-800">
          {headlines.map((h) => (
            <li key={`${h.source}-${h.title}`} className="py-2 text-sm">
              {h.url ? (
                <a
                  href={h.url}
                  target="_blank"
                  rel="noopener noreferrer"
                  className="text-slate-200 hover:text-sky-300 hover:underline"
                >
                  {h.title}
                </a>
              ) : (
                <span className="text-slate-200">{h.title}</span>
              )}
              <p className="text-xs text-slate-500">
                {h.source} ·{' '}
                {live ? formatAge(h.publishedAt) : new Date(h.publishedAt).toLocaleString()}
              </p>
            </li>
          ))}
        </ul>
      )}

      {empty && <p className="text-sm text-slate-400">{NO_NEWS_TEXT}</p>}
    </section>
  )
}

/** The Fear and Greed meter with its plain meaning and the provider's credit. */
function Mood({
  value,
  attribution,
}: {
  value: number
  attribution: { attribution: string; attributionUrl: string }
}) {
  const mood = moodOf(value)
  return (
    <div className="space-y-1">
      <p className="text-sm">
        <span className="text-slate-400">Crypto market mood: </span>
        <span className={`font-semibold ${MOOD_TONE_CLASS[mood.tone]}`}>
          {mood.label} ({value}/100)
        </span>
      </p>
      <div
        role="meter"
        aria-label="Fear and Greed Index"
        aria-valuemin={0}
        aria-valuemax={100}
        aria-valuenow={value}
        className="h-1.5 w-full rounded-full bg-slate-800"
      >
        <div
          className={`h-1.5 rounded-full ${MOOD_BAR_CLASS[mood.tone]}`}
          style={{ width: `${Math.min(100, Math.max(0, value))}%` }}
        />
      </div>
      <p className="text-xs text-slate-400">{mood.hint}</p>
      <p className="text-xs text-slate-500">
        Fear and Greed Index by{' '}
        <a
          href={attribution.attributionUrl}
          target="_blank"
          rel="noopener noreferrer"
          className="hover:underline"
        >
          {attribution.attribution}
        </a>
      </p>
    </div>
  )
}
