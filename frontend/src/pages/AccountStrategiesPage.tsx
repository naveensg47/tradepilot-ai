import { useSearchParams } from 'react-router'
import type { TradingStyle } from '../api/researchTypes'
import type { AccountStrategies, StrategyFinding, StrategySlice } from '../api/workshopTypes'
import { LoadError } from '../components/indexes/Notice'
import { PageTabs, type PageTab } from '../components/PageTabs'
import { FindingRow } from '../components/workshop/FindingRow'
import { PlaceCard } from '../components/workshop/PlaceCard'
import { SearchPanel } from '../components/workshop/SearchPanel'
import { WorkspaceTitle } from '../components/Workspace'
import { useAccountStrategies, useLeague } from '../hooks/useWorkshop'
import type { Broker } from '../lib/brokers'
import { TRADE_TYPE_LABELS, TRADE_TYPES } from '../lib/tradeTypes'
import { findsBy } from '../lib/workshop'

/**
 * Strategies of one broker account (ADR-0201): for each trade type and market the one in use and
 * those found on past prices, and the search for new ones. Every account that plugs into the
 * strategy workshop gets this page.
 *
 * @param broker the account
 * @param tabs the pages of its Strategies area
 */
export function AccountStrategiesPage({
  broker,
  tabs,
}: {
  broker: Broker
  tabs: readonly PageTab[]
}) {
  // The trade type is in the address, so a reload or a link opens the same one.
  const [params, setParams] = useSearchParams()
  const asked = params.get('tab')?.toUpperCase()
  const type = TRADE_TYPES.find((t) => t === asked) ?? 'SCALP'
  const strategies = useAccountStrategies(broker.id)
  const league = useLeague(broker.id)
  const playing = new Map(
    (league.data?.rows ?? []).filter((r) => r.level !== 'OUT').map((r) => [r.card.id, r.result]),
  )
  return (
    <div className="space-y-6">
      <WorkspaceTitle area={broker.name} title="Strategies" />
      <PageTabs label="Areas of Strategies" tabs={tabs} />
      {strategies.isPending && <p className="text-slate-400">Loading…</p>}
      {strategies.isError && !strategies.data && <LoadError what="the strategies" />}
      {strategies.data && (
        <>
          <SearchPanel account={broker.id} data={strategies.data} />
          <div role="tablist" aria-label="Trade type" className="strategy-tabs">
            {TRADE_TYPES.map((t) => (
              <button
                key={t}
                type="button"
                role="tab"
                aria-selected={t === type}
                onClick={() => setParams({ tab: t.toLowerCase() }, { replace: true })}
              >
                {TRADE_TYPE_LABELS[t]}
              </button>
            ))}
          </div>
          <p className="max-w-3xl text-sm text-slate-400">
            Results are the average per trade, as a share of the money at risk, after costs, on
            newer prices that played no part in choosing the strategy.
          </p>
          <div key={type} className="grid items-start gap-6 xl:grid-cols-2">
            {strategies.data.markets.map((m) => (
              <Market
                key={m.key}
                account={broker.id}
                market={m}
                type={type}
                data={strategies.data}
                playing={playing}
              />
            ))}
          </div>
        </>
      )}
    </div>
  )
}

/** One market of a trade type: what trades now, then what the search found. */
function Market({
  account,
  market,
  type,
  data,
  playing,
}: {
  account: string
  market: { key: string; name: string }
  type: TradingStyle
  data: AccountStrategies
  playing: ReadonlyMap<string, StrategySlice>
}) {
  const slot = data.slots.find((s) => s.market === market.key && s.type === type)
  const inUse = (slot?.picked ?? slot?.builtIn)?.card.id
  const findings = (data.found?.report.findings ?? []).filter((f) => f.card.id !== inUse)
  const passed = findsBy(findings, market.key, type, 'HELD_UP')
  const promising = findsBy(findings, market.key, type, 'PROMISING')
  const lost = findsBy(findings, market.key, type, 'FAILED')
  const rows = (list: StrategyFinding[]) => (
    <ul className="space-y-2">
      {list.map((f) => (
        <FindingRow
          key={f.card.id}
          account={account}
          finding={f}
          marketName={market.name}
          inLeague={playing.has(f.card.id)}
        />
      ))}
    </ul>
  )
  return (
    <section aria-label={market.name} className="min-w-0 space-y-3">
      <h2 className="text-lg font-semibold">{market.name}</h2>
      {slot && <PlaceCard account={account} slot={slot} played={playing.get(inUse ?? '')} />}
      {passed.length > 0 && rows(passed)}
      {promising.length > 0 && (
        <details open>
          <summary className="cursor-pointer text-sm text-slate-300">
            {promising.length} promising, not proven
          </summary>
          <div className="mt-2">{rows(promising)}</div>
        </details>
      )}
      {lost.length > 0 && (
        <details>
          <summary className="cursor-pointer text-sm text-slate-400">
            {lost.length} looked good at first, then lost on newer prices
          </summary>
          <div className="mt-2">{rows(lost)}</div>
        </details>
      )}
      {data.found && passed.length + promising.length === 0 && (
        <p className="text-sm text-slate-400">
          The search found nothing better here. What is in use stays.
        </p>
      )}
    </section>
  )
}
