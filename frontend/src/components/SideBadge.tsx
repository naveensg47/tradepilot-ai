/**
 * Green "Buy" or red "Sell" badge, the same on every page (ADR-0041), so the side of a trade or
 * call is read by colour before the words.
 */
export function SideBadge({ sell }: { sell: boolean }) {
  return (
    <span
      className={`inline-block w-11 shrink-0 rounded-md py-0.5 text-center text-xs font-semibold ${
        sell ? 'bg-rose-500/15 text-rose-300' : 'bg-emerald-500/15 text-emerald-300'
      }`}
    >
      {sell ? 'Sell' : 'Buy'}
    </span>
  )
}
