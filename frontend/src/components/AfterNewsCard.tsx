import { useQuery } from '@tanstack/react-query'
import { fetchAfterNews } from '../api/autopilotApi'
import type { AfterNewsRelease } from '../api/afterNewsTypes'
import { PHASE_LABEL, pauseLine, releaseStatusLine, setupLine } from '../lib/afterNews'
import { assetName } from '../lib/decisions'
import { formatPrice } from '../lib/format'
import { SectionHeader } from './SectionHeader'

/** Formats a price number the way the rest of the app shows prices. */
const price = (value: number) => formatPrice(String(value))

/** Badge colour per phase: amber while the news is out, sky while watching. */
const PHASE_CLASS: Record<AfterNewsRelease['phase'], string> = {
  WAITING: 'bg-slate-800 text-slate-300',
  SPIKE: 'bg-amber-500/15 text-amber-200',
  WATCHING: 'bg-sky-500/15 text-sky-200',
  DONE: 'bg-slate-800 text-slate-400',
}

/**
 * The after-the-news card (ADR-0078): the big news releases around now, the first 5-minute spike
 * of each, and any follow-through or reversal spotted and suggested to the AI. It also says when
 * the trader's own pause after big news lets the first trade in. Times are in the trader's zone.
 */
export function AfterNewsCard() {
  const news = useQuery({
    queryKey: ['autopilot', 'after-news'],
    queryFn: fetchAfterNews,
    refetchInterval: 60_000,
  })
  const releases = news.data?.releases ?? []
  return (
    <section aria-label="After the news" className="surface space-y-3 p-5">
      <SectionHeader
        icon="bolt"
        title="After the news"
        subtitle="The move after big news, once the first spike settles"
      />
      {news.isPending && <p className="text-sm text-slate-400">Loading…</p>}
      {news.error && <p className="text-sm text-rose-300">Could not load the news releases.</p>}
      {news.data && !news.data.enabled && (
        <p className="text-sm text-slate-400">The after-the-news setup is switched off.</p>
      )}
      {news.data?.enabled && releases.length === 0 && (
        <p className="text-sm text-slate-400">No big news in the next 24 hours.</p>
      )}
      {news.data?.enabled && releases.length > 0 && (
        <ul className="space-y-3">
          {releases.map((r) => {
            const pause = pauseLine(r, news.data.pauseAfterMinutes)
            return (
              <li key={`${r.symbol}-${r.event}-${r.releasedAt}`} className="space-y-1">
                <div className="flex items-center gap-2">
                  <span className="font-medium">
                    {assetName(r.symbol)} · {r.event}
                  </span>
                  <span className={`rounded-full px-2 py-0.5 text-xs ${PHASE_CLASS[r.phase]}`}>
                    {PHASE_LABEL[r.phase]}
                  </span>
                </div>
                <p className="text-sm text-slate-300">{releaseStatusLine(r, price)}</p>
                {pause && <p className="text-xs text-amber-200/80">{pause}</p>}
                {r.setups.map((s) => (
                  <p
                    key={s.at + s.kind}
                    className="rounded bg-sky-500/10 p-1.5 text-xs text-sky-200"
                  >
                    {setupLine(s, price)}
                  </p>
                ))}
              </li>
            )
          })}
        </ul>
      )}
      <p className="text-xs text-slate-500">
        A suggestion for the AI, not a trade by itself: the AI decides, and your pause after big
        news and every other safety check still apply.
      </p>
    </section>
  )
}
