import { useQuery } from '@tanstack/react-query'
import { fetchOpeningBell } from '../api/autopilotApi'
import type { OpeningBellOpen } from '../api/autopilotTypes'
import { assetName } from '../lib/decisions'
import { formatPrice } from '../lib/format'
import { openStatusLine, setupLine, waitingLabel } from '../lib/openingBell'
import { SectionHeader } from './SectionHeader'

/** Formats a price number the way the rest of the app shows prices. */
const price = (value: number) => formatPrice(String(value))

/** Badge colour per phase: sky while watching, slate otherwise. */
const PHASE_CLASS: Record<OpeningBellOpen['phase'], string> = {
  WAITING: 'bg-slate-800 text-slate-300',
  MARKING_RANGE: 'bg-amber-500/15 text-amber-200',
  WATCHING: 'bg-sky-500/15 text-sky-200',
  DONE: 'bg-slate-800 text-slate-400',
}

/** Short badge text per phase. */
const PHASE_LABEL: Record<OpeningBellOpen['phase'], string> = {
  WAITING: 'Later today',
  MARKING_RANGE: 'Marking range',
  WATCHING: 'Watching',
  DONE: 'Done',
}

/**
 * The opening-bell card (ADR-0074): each instrument's London and New York opens today, the opening
 * range of their first 15 minutes, and any breakout or fake-out spotted and suggested to the AI
 * (an AI read follows only when the day's AI budget allows). Times are
 * shown in the trader's own time zone.
 */
export function OpeningBellCard() {
  const bell = useQuery({
    queryKey: ['autopilot', 'opening-bell'],
    queryFn: fetchOpeningBell,
    refetchInterval: 60_000,
  })
  return (
    <section aria-label="Opening bell" className="surface space-y-3 p-5">
      <SectionHeader
        icon="clock"
        title="Opening bell"
        subtitle="Fast moves right after London and New York open"
      />
      {bell.isPending && <p className="text-sm text-slate-400">Loading…</p>}
      {bell.error && <p className="text-sm text-rose-300">Could not load the market opens.</p>}
      {bell.data && !bell.data.enabled && (
        <p className="text-sm text-slate-400">The opening-bell setup is switched off.</p>
      )}
      {bell.data?.enabled && (
        <ul className="space-y-3">
          {bell.data.opens.map((open) => (
            <li key={`${open.symbol}-${open.session}`} className="space-y-1">
              <div className="flex items-center gap-2">
                <span className="font-medium">
                  {assetName(open.symbol)} · {open.session}
                </span>
                <span className={`rounded-full px-2 py-0.5 text-xs ${PHASE_CLASS[open.phase]}`}>
                  {open.phase === 'WAITING' ? waitingLabel(open) : PHASE_LABEL[open.phase]}
                </span>
              </div>
              <p className="text-sm text-slate-300">{openStatusLine(open, price)}</p>
              {open.setups.map((s) => (
                <p key={s.at + s.kind} className="rounded bg-sky-500/10 p-1.5 text-xs text-sky-200">
                  {setupLine(s, price)}
                </p>
              ))}
            </li>
          ))}
        </ul>
      )}
      <p className="text-xs text-slate-500">
        A suggestion for the AI, not a trade by itself: the AI reads it when today&apos;s AI budget
        allows, decides for itself, and every safety check still applies.
      </p>
    </section>
  )
}
