import type { IndexMove } from '../../api/indexesTypes'
import { useIndexBreadth } from '../../hooks/useIndexes'
import { formatWhen } from '../../lib/format'
import { signedPct } from '../../lib/indexes'
import { moneyTone } from '../../lib/money'
import { LoadError } from './Notice'

/**
 * What carries the market today: sectors and the largest shares, strongest first (ADR-0199). It
 * shows whether many carry a move or only a few. To look at only: no trade rule uses it.
 */
export function BreadthCard() {
  const breadth = useIndexBreadth()
  const data = breadth.data
  const all = data ? [...data.sectors, ...data.shares] : []
  const up = all.filter((m) => m.changePct > 0).length
  return (
    <section aria-label="What moves the market" className="surface home-panel p-4">
      <div className="mb-2 flex flex-wrap items-center justify-between gap-2">
        <h2 className="card-title">What moves the market</h2>
        {data?.at && <span className="text-xs text-slate-400">{formatWhen(data.at)}</span>}
      </div>
      {breadth.isPending && <p className="text-sm text-slate-400">Loading…</p>}
      {breadth.isError && !data && <LoadError what="sectors and shares" />}
      {data && all.length === 0 && (
        <p className="text-sm text-slate-400">No sector or share prices right now.</p>
      )}
      {all.length > 0 && (
        <>
          <p className="mb-3 text-sm text-slate-300">
            {up} of {all.length} are up since the previous close.
          </p>
          <div className="grid gap-x-8 gap-y-4 sm:grid-cols-2 lg:grid-cols-1">
            <Moves title="Sectors" moves={data?.sectors ?? []} />
            <Moves title="Large shares" moves={data?.shares ?? []} />
          </div>
        </>
      )}
    </section>
  )
}

/** One list, strongest first, each with a bar to the left (down) or right (up) of the middle. */
function Moves({ title, moves }: { title: string; moves: readonly IndexMove[] }) {
  const most = Math.max(0.5, ...moves.map((m) => Math.abs(m.changePct)))
  return (
    <div>
      <h3 className="mb-1 text-xs text-slate-400">{title}</h3>
      <ul className="text-sm tabular-nums">
        {[...moves]
          .sort((a, b) => b.changePct - a.changePct)
          .map((m) => {
            const width = (Math.abs(m.changePct) / most) * 50
            return (
              <li key={m.name} className="flex items-center gap-3 py-1">
                <span className="w-28 shrink-0 truncate">{m.name}</span>
                <span aria-hidden className="relative h-1.5 grow rounded bg-slate-800">
                  <span
                    className={`absolute h-full rounded ${m.changePct < 0 ? 'bg-rose-400' : 'bg-emerald-400'}`}
                    style={{ width: `${width}%`, left: `${m.changePct < 0 ? 50 - width : 50}%` }}
                  />
                </span>
                <span className={`w-16 shrink-0 text-right ${moneyTone(m.changePct)}`}>
                  {signedPct(m.changePct)}
                </span>
              </li>
            )
          })}
      </ul>
    </div>
  )
}
