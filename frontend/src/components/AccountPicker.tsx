import type { AccountChoice } from '../hooks/useAccountChoice'
import { RESULT_LABELS, VENUES } from '../lib/venue'

/**
 * "Testnet" or "Real money" above results (ADR-0153). The two are never added together, so there is
 * no "both".
 *
 * @param choice the page's choice, from useAccountChoice
 */
export function AccountPicker({ choice }: { choice: AccountChoice }) {
  return (
    <div
      role="group"
      aria-label="Account"
      className="flex w-fit flex-wrap gap-1 rounded-lg bg-slate-950/60 p-1 text-sm ring-1 ring-slate-800"
    >
      {VENUES.map((venue) => {
        const shown = choice.account === venue
        const tone =
          venue === 'LIVE' ? 'bg-rose-500/20 text-rose-100' : 'bg-sky-500/20 text-sky-100'
        return (
          <button
            key={venue}
            type="button"
            aria-pressed={shown}
            onClick={() => choice.setAccount(venue)}
            className={`rounded-md px-3 py-1 ${shown ? tone : 'text-slate-400 hover:text-slate-200'}`}
          >
            {RESULT_LABELS[venue]}
          </button>
        )
      })}
    </div>
  )
}
