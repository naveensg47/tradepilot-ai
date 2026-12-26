import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import {
  checkStrategyHealthNow,
  fetchStrategyHealth,
  fetchStrategyLive,
  retireStrategy,
} from '../api/researchApi'
import type {
  AdoptedStrategy,
  SearchResult,
  StrategyHealth,
  StrategyLive,
} from '../api/researchTypes'
import { assetName } from '../lib/decisions'
import { formatClock } from '../lib/discipline'
import {
  candleWord,
  exitRule,
  FAMILY_LABELS,
  groupInUse,
  HEALTH_CLASS,
  HEALTH_LABELS,
  healthOf,
  type InUseItem,
  STYLE_HINTS,
  STYLE_LABELS,
} from '../lib/research'
import { STYLES } from '../lib/signals'
import { ADOPTED_KEY, HEALTH_KEY, LIVE_KEY, SEARCHES_KEY } from '../lib/strategyKeys'
import { liveLine, type Slot, slotAdvice } from '../lib/strategySlots'

/** Props of {@link StrategySlots}. */
interface StrategySlotsProps {
  symbols: readonly string[]
  adopted: AdoptedStrategy[]
  /** What the newest search covering a slot found; undefined while loading. */
  resultOf: (slot: Slot) => SearchResult | null | undefined
  /** The slot whose strategies are listed below, or null. */
  chosen: Slot | null
  onChoose: (slot: Slot) => void
}

/**
 * The trader's strategies (ADR-0136): for each market one place for a scalp, an intraday and a
 * swing strategy. They trade beside the AI's own reads. An empty slot says what the newest search
 * found for it, and says so plainly when leaving it empty is the better choice.
 */
export function StrategySlots({
  symbols,
  adopted,
  resultOf,
  chosen,
  onChoose,
}: StrategySlotsProps) {
  const queryClient = useQueryClient()
  const health = useQuery({ queryKey: HEALTH_KEY, queryFn: fetchStrategyHealth })
  const live = useQuery({
    queryKey: LIVE_KEY,
    queryFn: fetchStrategyLive,
    refetchInterval: 60_000,
    enabled: adopted.length > 0,
  })
  const checkNow = useMutation({
    mutationFn: checkStrategyHealthNow,
    onSuccess: () => {
      for (const queryKey of [HEALTH_KEY, ADOPTED_KEY, SEARCHES_KEY, LIVE_KEY]) {
        void queryClient.invalidateQueries({ queryKey })
      }
    },
  })
  const items = groupInUse(adopted)
  const actions = health.data?.actions ?? []
  return (
    <section aria-label="Your strategies" className="space-y-4">
      <div className="space-y-1">
        <h2 className="text-lg font-semibold">Your strategies</h2>
        <p className="max-w-3xl text-sm text-slate-300">
          Pick up to three for each market. They trade beside the AI, which keeps reading the market
          and finding its own trades. An empty slot is fine.
        </p>
        <p className="max-w-3xl text-sm text-slate-400">
          Each market runs one trade at a time. While a swing trade is open, which can be days, no
          other trade starts on that market.
        </p>
      </div>
      {symbols.map((symbol) => (
        <section key={symbol} aria-label={`${assetName(symbol)} strategies`} className="space-y-2">
          <h3 className="font-semibold text-slate-200">{assetName(symbol)}</h3>
          <ul className="grid gap-3 md:grid-cols-3">
            {STYLES.map((style) => {
              const slot = { symbol, style }
              const item = items.find((i) => i.symbol === symbol && i.style === style)
              return (
                <SlotCard
                  key={style}
                  slot={slot}
                  item={item ?? null}
                  result={resultOf(slot)}
                  health={item ? healthOf(item, health.data?.latest ?? []) : null}
                  live={(live.data ?? []).filter((l) => l.symbol === symbol && l.style === style)}
                  chosen={chosen?.symbol === symbol && chosen.style === style}
                  onChoose={() => onChoose(slot)}
                />
              )
            })}
          </ul>
        </section>
      ))}
      {items.length > 0 && (
        <div className="flex flex-wrap items-center gap-3">
          <p className="max-w-2xl text-xs text-slate-400">
            The AI must agree before each of these trades. Every morning at 07:00 each strategy is
            tested again on the last 90 days. If one you picked stops working you get a suggestion;
            it is not switched without you.
          </p>
          <button
            type="button"
            disabled={checkNow.isPending}
            onClick={() => checkNow.mutate()}
            className="rounded-md border border-slate-600 px-2 py-1 text-xs text-slate-300 hover:border-slate-400 disabled:opacity-50"
          >
            {checkNow.isPending ? 'Testing…' : 'Test them now'}
          </button>
          {checkNow.isError && (
            <p role="alert" className="text-xs text-rose-300">
              Could not test them now. Try again in a minute.
            </p>
          )}
        </div>
      )}
      {actions.length > 0 && <HealthActions actions={actions} />}
    </section>
  )
}

/** One slot: the strategy in it with how it is doing, or what could go in. */
function SlotCard({
  slot,
  item,
  result,
  health,
  live,
  chosen,
  onChoose,
}: {
  slot: Slot
  item: InUseItem | null
  result: SearchResult | null | undefined
  health: StrategyHealth | null
  live: StrategyLive[]
  chosen: boolean
  onChoose: () => void
}) {
  const queryClient = useQueryClient()
  const retire = useMutation({
    mutationFn: retireStrategy,
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ADOPTED_KEY }),
  })
  const name = `${STYLE_LABELS[slot.style].toLowerCase()} strategy for ${assetName(slot.symbol)}`
  const advice = slotAdvice(result, slot)
  const usable = advice.heldUp + advice.promising
  const button =
    'rounded-md border border-slate-600 px-3 py-1.5 text-sm text-slate-200 hover:border-slate-400'
  return (
    <li
      aria-label={`${assetName(slot.symbol)} ${STYLE_LABELS[slot.style]}`}
      className={`flex flex-col gap-3 rounded-xl border bg-slate-900 p-4 ${
        chosen ? 'border-sky-500' : 'border-slate-800'
      }`}
    >
      <div>
        <h4 className="font-medium text-slate-100">{STYLE_LABELS[slot.style]}</h4>
        <p className="text-xs text-slate-400">{STYLE_HINTS[slot.style]}</p>
      </div>
      <div className="grow space-y-1 text-sm">
        {item ? (
          <InSlot item={item} health={health} live={live} />
        ) : (
          <>
            <p className="text-slate-300">Empty</p>
            <p className="text-slate-400">{result === undefined ? 'Loading…' : advice.text}</p>
          </>
        )}
      </div>
      <div className="flex flex-wrap gap-2">
        {(item || result) && (
          <button
            type="button"
            aria-label={`${item ? 'Change' : usable > 0 ? 'Choose' : 'See results for'} the ${name}`}
            aria-pressed={chosen}
            onClick={onChoose}
            className={
              !item && advice.heldUp > 0
                ? 'rounded-md bg-sky-600 px-3 py-1.5 text-sm font-semibold text-white hover:bg-sky-500'
                : button
            }
          >
            {item ? 'Change' : usable > 0 ? 'Choose' : 'See results'}
          </button>
        )}
        {item && (
          <button
            type="button"
            aria-label={`Stop using the ${name}`}
            disabled={retire.isPending}
            onClick={() => retire.mutate(item.retireId)}
            className={button}
          >
            Stop using
          </button>
        )}
      </div>
      {retire.isError && (
        <p role="alert" className="text-xs text-rose-300">
          Could not stop it. Try again.
        </p>
      )}
    </li>
  )
}

/** The strategy or playbook in a slot: rules, real trades, last look and health. */
function InSlot({
  item,
  health,
  live,
}: {
  item: InUseItem
  health: StrategyHealth | null
  live: StrategyLive[]
}) {
  const newest = live.find((l) => l.note != null)
  return (
    <>
      <p className="font-medium text-slate-100">
        {item.single ? FAMILY_LABELS[item.single.family] : 'Playbook'}{' '}
        <span className="font-normal text-slate-400">· {candleWord(item.timeframe)} candles</span>
      </p>
      {item.single ? (
        <p className="text-slate-400">{exitRule(item.single)}</p>
      ) : (
        <PlaybookParts item={item} />
      )}
      <p className="text-slate-200">{liveLine(live)}</p>
      {newest?.checkedAt && (
        <p className="text-xs text-slate-400">
          {formatClock(newest.checkedAt)}: {newest.note}
        </p>
      )}
      {health ? (
        <>
          <span
            className={`inline-block rounded-full px-2 py-0.5 text-xs ring-1 ${HEALTH_CLASS[health.status]}`}
          >
            {HEALTH_LABELS[health.status]}
          </span>
          <p className="text-xs text-slate-400">{health.report.reason}</p>
        </>
      ) : (
        <p className="text-xs text-slate-400">First 90-day test at 07:00.</p>
      )}
    </>
  )
}

/** A playbook in use: which strategy trades in which market. */
function PlaybookParts({ item }: { item: InUseItem }) {
  const part = (a: AdoptedStrategy | null) =>
    a
      ? `${FAMILY_LABELS[a.family]}${a.withTrendOnly ? ', with the trend only' : ''}`
      : 'stand aside'
  return (
    <p className="text-slate-400">
      Trending: {part(item.trending)}. Sideways: {part(item.ranging)}. Choppy: stand aside.
    </p>
  )
}

/** What the daily checks did lately: replacements, stops and suggestions. */
function HealthActions({ actions }: { actions: StrategyHealth[] }) {
  const word = { REPLACED: 'Replaced', RETIRED: 'Stopped', SUGGESTED: 'Suggestion', NONE: '' }
  return (
    <details className="rounded-lg border border-slate-800 p-3">
      <summary className="cursor-pointer text-sm text-slate-300">
        What the daily test changed or suggested ({actions.length})
      </summary>
      <ul className="mt-2 space-y-2 text-xs">
        {actions.map((a) => (
          <li key={a.id} className="space-y-0.5">
            <p className="text-slate-200">
              <span className="font-medium">{word[a.action]}</span> · {assetName(a.symbol)} ·{' '}
              {STYLE_LABELS[a.style]} · {formatClock(a.checkedAt)}
            </p>
            <p className="text-slate-400">
              {a.report.description}. {a.report.reason} {a.report.outcome ?? ''}
            </p>
          </li>
        ))}
      </ul>
    </details>
  )
}
