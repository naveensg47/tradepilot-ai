import { useState } from 'react'
import type { LeagueLevel, StrategyLeague } from '../api/workshopTypes'
import { LoadError } from '../components/indexes/Notice'
import { PageTabs, type PageTab } from '../components/PageTabs'
import { LeagueRowItem } from '../components/workshop/LeagueRowItem'
import { WorkspaceTitle } from '../components/Workspace'
import { useLeague } from '../hooks/useWorkshop'
import type { Broker } from '../lib/brokers'
import { TRADE_TYPE_LABELS, TRADE_TYPES, type TradeTypeFilter } from '../lib/tradeTypes'
import { leagueNews, LEVEL_LABELS, wholeMoney } from '../lib/workshop'

const LEVELS: readonly LeagueLevel[] = ['PROVEN', 'AHEAD', 'STARTING', 'BEHIND', 'OUT']
const FILTERS: readonly TradeTypeFilter[] = ['ALL', ...TRADE_TYPES]

/**
 * The strategy league of one broker account (ADR-0201): every strategy trades on paper with the same
 * money, on prices that came after it joined.
 *
 * @param broker the account
 * @param tabs the pages of its Strategies area
 */
export function LeaguePage({ broker, tabs }: { broker: Broker; tabs: readonly PageTab[] }) {
  const league = useLeague(broker.id)
  const [filter, setFilter] = useState<TradeTypeFilter>('ALL')
  return (
    <div className="max-w-5xl space-y-6">
      <WorkspaceTitle area={broker.name} title="Strategy league">
        <div role="group" aria-label="Trade type" className="segments">
          {FILTERS.map((f) => (
            <button key={f} type="button" aria-pressed={f === filter} onClick={() => setFilter(f)}>
              {f === 'ALL' ? 'All' : TRADE_TYPE_LABELS[f]}
            </button>
          ))}
        </div>
      </WorkspaceTitle>
      <PageTabs label="Areas of Strategies" tabs={tabs} />
      {league.isPending && <p className="text-slate-400">Loading…</p>}
      {league.isError && !league.data && <LoadError what="the league" />}
      {league.data && <Table account={broker.id} league={league.data} filter={filter} />}
    </div>
  )
}

/** The rules in short, then the members by level. */
function Table({
  account,
  league,
  filter,
}: {
  account: string
  league: StrategyLeague
  filter: TradeTypeFilter
}) {
  const rows = league.rows.filter((r) => filter === 'ALL' || r.card.type === filter)
  const money = (value: number) => wholeMoney(value, league.stake.currency)
  return (
    <>
      <section aria-label="League rules" className="surface space-y-1 p-4 text-sm">
        <p className="font-medium text-slate-100">{leagueNews(league)}</p>
        <p className="text-slate-400">
          Each starts with {money(league.stake.start)} on paper and risks{' '}
          {money(league.stake.perTrade)} a trade, only on prices that come after it joined. Before{' '}
          {league.enoughTrades} trades a result means little. After that, a strategy in profit moves
          up, and one without profit leaves unless it is in use.
        </p>
      </section>
      {LEVELS.map((level) => {
        const members = rows.filter((r) => r.level === level)
        return (
          members.length > 0 && (
            <section key={level} aria-label={LEVEL_LABELS[level]} className="space-y-2">
              <h2 className="card-title">
                {LEVEL_LABELS[level]} ({members.length})
              </h2>
              <ul className="space-y-2">
                {members.map((r) => (
                  <LeagueRowItem key={r.id} account={account} league={league} row={r} />
                ))}
              </ul>
            </section>
          )
        )
      })}
      {league.rows.length > 0 && rows.length === 0 && (
        <p className="text-sm text-slate-400">None of this trade type.</p>
      )}
    </>
  )
}
