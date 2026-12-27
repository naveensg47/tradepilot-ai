import type { LuckMessage } from '../lib/luck'

/**
 * Says in plain words that nothing found beats luck, or that an older search must be repeated to
 * know (ADR-0150). Information only: it changes nothing the autopilot does.
 */
export function LuckNote({ message }: { message: LuckMessage }) {
  if (message === 'SEARCH_AGAIN') {
    return (
      <p aria-label="Luck" className="text-sm text-amber-200">
        This search is from before the luck check. Search again to see which ones beat luck.
      </p>
    )
  }
  return (
    <aside
      aria-label="Luck"
      className="rounded-lg border border-amber-500/30 bg-amber-500/5 p-3 text-sm text-slate-300"
    >
      <p>
        <span className="font-medium text-amber-200">Nothing found here beats luck.</span> The
        results below could all be chance, so do not count on a profit.
      </p>
      <details className="mt-1 text-xs text-slate-400">
        <summary className="cursor-pointer">Why</summary>
        <p className="mt-1">
          The search tries thousands of combinations, so some look good by chance. A strategy passes
          only when that many tries without any skill would rarely give one as good. A small real
          edge can fail this too: it needs more months of trades to show.
        </p>
      </details>
    </aside>
  )
}
