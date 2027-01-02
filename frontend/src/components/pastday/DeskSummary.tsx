import type { ReactNode } from 'react'
import type { DeskTotals } from '../../lib/dayDesk'
import { moneyTone } from '../../lib/money'
import { dayMoney, TRADER_NAMES, type Trader } from '../../lib/pastDay'

/**
 * One trader's account at the clock's time (ADR-0213): total, already booked and still running.
 *
 * @param selected whether its trades are the ones on the page
 * @param onSelect shows its trades; leave out when there is nothing to choose
 */
export function DeskSummary({
  who,
  totals,
  currency,
  selected = false,
  onSelect,
}: {
  who: Trader
  totals: DeskTotals
  currency: 'USD' | 'INR'
  selected?: boolean
  onSelect?: () => void
}) {
  return (
    <section
      aria-label={`${TRADER_NAMES[who]} so far`}
      className={`surface p-4 ${onSelect && selected ? 'ring-1 ring-sky-500/60' : ''}`}
    >
      <div className="flex items-center justify-between gap-3">
        <h2 className="text-sm font-medium text-slate-200">{TRADER_NAMES[who]}</h2>
        {onSelect && (
          <button
            type="button"
            aria-pressed={selected}
            onClick={onSelect}
            className="text-xs text-sky-300 hover:underline aria-pressed:text-slate-400 aria-pressed:no-underline"
          >
            {selected ? 'Shown below' : 'Show trades'}
          </button>
        )}
      </div>
      <p className={`mt-1 text-3xl font-semibold tabular-nums ${moneyTone(totals.total)}`}>
        {dayMoney(totals.total, currency)}
      </p>
      <dl className="mt-3 grid grid-cols-3 gap-2 text-sm tabular-nums">
        <Figure label="Booked">
          <span className={moneyTone(totals.booked)}>{dayMoney(totals.booked, currency)}</span>
        </Figure>
        <Figure label={`Running (${totals.open})`}>
          <span className={moneyTone(totals.running)}>{dayMoney(totals.running, currency)}</span>
        </Figure>
        <Figure label="Won">
          {totals.closed === 0 ? '–' : `${totals.won} of ${totals.closed}`}
        </Figure>
      </dl>
    </section>
  )
}

/** One number with its name above it. */
function Figure({ label, children }: { label: string; children: ReactNode }) {
  return (
    <div>
      <dt className="text-xs text-slate-400">{label}</dt>
      <dd className="font-medium text-slate-200">{children}</dd>
    </div>
  )
}
