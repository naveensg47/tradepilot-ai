import type {
  AdoptedStrategy,
  StrategyHealth,
  StrategyLive,
  StrategySearch,
  Verdict,
} from '../api/researchTypes'
import { assetName } from '../lib/decisions'
import { formatClock } from '../lib/discipline'
import { luckMessage } from '../lib/luck'
import { groupInUse, healthOf, monthsBetween } from '../lib/research'
import { foundFor, type FoundStrategy, type Slot, slotAdvice } from '../lib/strategySlots'
import { AfterPickingNote } from './AfterPickingNote'
import { LuckNote } from './LuckNote'
import { StrategyInUse } from './StrategyInUse'
import { StrategyRow } from './StrategyRow'

/** Props of {@link MarketStrategies}. */
interface MarketStrategiesProps {
  slot: Slot
  adopted: AdoptedStrategy[]
  /** The newest finished search that covers the slot; null for none, undefined while loading. */
  search: StrategySearch | null | undefined
  health: StrategyHealth[]
  live: StrategyLive[]
  /** What a strategy trade risks now, percent of the balance; null while unknown. */
  riskPct: number | null
}

/** One market inside a trade type: the strategy in use, then the ones the tests found. */
export function MarketStrategies({
  slot,
  adopted,
  search,
  health,
  live,
  riskPct,
}: MarketStrategiesProps) {
  const mine = (c: Slot) => c.symbol === slot.symbol && c.style === slot.style
  const item = groupInUse(adopted.filter(mine)).at(0) ?? null
  const all = foundFor(search, slot)
  const luck = luckMessage(all.map((f) => f.item))
  const usesIt = (f: FoundStrategy) =>
    item?.key === `p${f.id}` || item?.single?.candidateId === f.id
  const others = (verdict: Verdict) => all.filter((f) => f.item.verdict === verdict && !usesIt(f))
  const passed = others('HELD_UP')
  const promising = others('PROMISING')
  const lost = others('FAILED')
  const window = search?.result?.windows.find((w) => w.symbol === slot.symbol)
  const rows = (list: FoundStrategy[]) =>
    search && (
      <ul className="space-y-2">
        {list.map((f) => (
          <StrategyRow
            key={f.id}
            found={f}
            searchId={search.id}
            candidates={search.result?.candidates ?? []}
            window={window}
            riskPct={riskPct}
          />
        ))}
      </ul>
    )
  const market = assetName(slot.symbol)
  return (
    <section aria-label={market} className="min-w-0 space-y-3">
      <div className="flex flex-wrap items-baseline justify-between gap-2">
        <h2 className="text-lg font-semibold">{market}</h2>
        {search && window && (
          <p className="text-xs text-slate-400">
            Searched {formatClock(search.startedAt)}, checked on the newest{' '}
            {monthsBetween(window.split, window.to)} months
          </p>
        )}
      </div>
      {item ? (
        <StrategyInUse
          item={item}
          tested={all.find(usesIt) ?? null}
          candidates={search?.result?.candidates ?? []}
          window={window}
          riskPct={riskPct}
          health={healthOf(item, health)}
          live={live.filter(mine)}
        />
      ) : (
        <p className="rounded-xl border border-dashed border-slate-700 p-4 text-sm text-slate-300">
          No strategy in use.{' '}
          {search === undefined ? 'Loading…' : slotAdvice(search?.result, slot).text}
        </p>
      )}
      {luck && <LuckNote message={luck} />}
      {/* That record is about the older checks, so it stands only beside their passes. */}
      {luck === 'SEARCH_AGAIN' && <AfterPickingNote slot={slot} />}
      {passed.length > 0 && rows(passed)}
      {promising.length > 0 && (
        <details open={passed.length === 0 && !item}>
          <summary className="cursor-pointer text-sm text-slate-300">
            {promising.length} promising, not proven
          </summary>
          <div className="mt-2">{rows(promising)}</div>
        </details>
      )}
      {lost.length > 0 && (
        <details>
          <summary className="cursor-pointer text-sm text-slate-400">
            {lost.length} lost money on new data
          </summary>
          <div className="mt-2">{rows(lost)}</div>
        </details>
      )}
    </section>
  )
}
