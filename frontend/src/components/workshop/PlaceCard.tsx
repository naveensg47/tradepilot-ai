import { errorText } from '../../api/http'
import { stopStrategy } from '../../api/workshopApi'
import type { StrategySlice, StrategySlot } from '../../api/workshopTypes'
import { useWorkshopChange } from '../../hooks/useWorkshop'
import { formatDay } from '../../lib/format'
import { candleWord } from '../../lib/research'
import { shareOfRisk, wonSlice } from '../../lib/workshop'
import { StrategyWords } from './StrategyWords'

/** The strategy that trades one market and trade type now: the picked one, or the account's own. */
export function PlaceCard({
  account,
  slot,
  played,
}: {
  account: string
  slot: StrategySlot
  /** Its results in the league, when it plays there. */
  played: StrategySlice | undefined
}) {
  const stop = useWorkshopChange(account, () => stopStrategy(account, slot.market, slot.type))
  const now = slot.picked ?? slot.builtIn
  if (!now) {
    return (
      <p className="rounded-xl border border-dashed border-slate-700 p-4 text-sm text-slate-300">
        No strategy in use here.
      </p>
    )
  }
  return (
    <section aria-label="In use" className="surface space-y-3 p-4">
      <div className="flex flex-wrap items-start justify-between gap-2">
        <div>
          <p className="text-xs text-emerald-300">
            {now.since ? `You picked it, in use since ${formatDay(now.since)}` : 'In use'}
          </p>
          <h3 className="text-base font-semibold">{now.card.name}</h3>
          <p className="text-xs text-slate-400">
            {now.card.name === now.card.kind ? '' : `${now.card.kind} · `}
            {candleWord(now.card.candle)} candles
          </p>
        </div>
        {slot.picked && slot.builtIn && (
          <button
            type="button"
            className="desk-link"
            disabled={stop.isPending}
            onClick={() => stop.mutate(undefined)}
          >
            Go back to {slot.builtIn.card.name}
          </button>
        )}
      </div>
      <StrategyWords card={now.card} />
      <p className="text-sm text-slate-300">
        <span className="font-medium text-slate-100">On past prices:</span> {now.pastTest}
      </p>
      {played && played.trades > 0 && (
        <p className="text-sm text-slate-300">
          <span className="font-medium text-slate-100">In the league:</span> {wonSlice(played)},{' '}
          <span className={played.average > 0 ? 'text-emerald-300' : 'text-rose-300'}>
            {shareOfRisk(played.average)}
          </span>{' '}
          of the money at risk per trade.
        </p>
      )}
      {stop.error && (
        <p role="alert" className="text-sm text-rose-300">
          {errorText(stop.error, 'Could not stop it.')}
        </p>
      )}
    </section>
  )
}
