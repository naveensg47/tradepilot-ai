import { useEffect, useRef } from 'react'
import { clockText } from '../../lib/dayReplay'
import { moneyTone } from '../../lib/money'
import { TRADER_NAMES, type PastDayMoment } from '../../lib/pastDay'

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
