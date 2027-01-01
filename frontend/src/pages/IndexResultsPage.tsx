import { useQuery } from '@tanstack/react-query'
import { fetchIndexes, INDEXES_KEY } from '../api/indexesApi'
import type { IndexMarket, IndexSuggestion } from '../api/indexesTypes'
import { SideBadge } from '../components/SideBadge'
import { WorkspaceTitle } from '../components/Workspace'
import {
  indexPrice,
  paperRecord,
  signedIndexPoints,
  signedRupees,
  tradingDay,
} from '../lib/indexes'
import { moneyTone } from '../lib/money'

/**
 * Results of the Zerodha account (/zerodha/results, ADR-0196): every ended Nifty and Sensex
 * suggestion, in rupees and apart from the Delta account's dollars.
 */
export function IndexResultsPage() {
  const indexes = useQuery({
    queryKey: INDEXES_KEY,
    queryFn: fetchIndexes,
    refetchInterval: 60_000,
  })
  return (
    <div className="max-w-5xl space-y-5">
      <WorkspaceTitle area="Zerodha" title="Paper results" />
      {indexes.isPending && <p className="text-slate-400">Loading…</p>}
      {indexes.error && !indexes.data && (
        <p role="alert" className="text-rose-300">
          Could not load the results. Reload the page to try again.
        </p>
      )}
      {indexes.data && (
        <Record markets={indexes.data.markets} suggestions={indexes.data.suggestions} />
      )}
    </div>
  )
}

/** The paper record: one line with the sum, then every ended suggestion, newest first. */
function Record({
  markets,
  suggestions,
}: {
  markets: IndexMarket[]
  suggestions: IndexSuggestion[]
}) {
  const record = paperRecord(suggestions)
  const nameOf = (key: string) => markets.find((m) => m.key === key)?.name ?? key
  return (
    <section aria-label="Paper results" className="surface p-5">
      {!record && <p className="text-sm text-slate-400">No suggestion has ended yet.</p>}
      {record && (
        <>
          <p className="text-sm">
            {record.won} of {record.ended} won,{' '}
            <span className={`font-semibold ${moneyTone(record.rupees)}`}>
              {signedRupees(record.rupees)}
            </span>{' '}
            with one futures lot each, after estimated costs.
          </p>
          <div className="mt-3 overflow-x-auto">
            <table className="w-full text-sm tabular-nums">
              <thead className="text-left text-xs text-slate-400">
                <tr>
                  <th className="py-1 pr-3 font-normal">Ended</th>
                  <th className="py-1 pr-3 font-normal">Trade</th>
                  <th className="py-1 pr-3 text-right font-normal">Entry and exit</th>
                  <th className="py-1 pr-3 text-right font-normal">Points</th>
                  <th className="py-1 text-right font-normal">One lot</th>
                </tr>
              </thead>
              <tbody>
                {suggestions.map(
                  (s) =>
                    s.netPoints != null && (
                      <tr key={s.id} className="border-t border-slate-800">
                        <td className="py-2 pr-3 whitespace-nowrap">
                          {s.exitDay && tradingDay(s.exitDay)}
                        </td>
                        <td className="py-2 pr-3 whitespace-nowrap">
                          <SideBadge sell={s.side === 'SELL'} /> {nameOf(s.market)}
                        </td>
                        <td className="py-2 pr-3 text-right whitespace-nowrap">
                          {indexPrice(s.entry)} → {indexPrice(s.exit)}
                        </td>
                        <td className={`py-2 pr-3 text-right ${moneyTone(s.netPoints)}`}>
                          {signedIndexPoints(s.netPoints)}
                        </td>
                        <td className={`py-2 text-right ${moneyTone(s.netPoints)}`}>
                          {signedRupees(s.netPoints * s.lotSize)}
                        </td>
                      </tr>
                    ),
                )}
              </tbody>
            </table>
          </div>
        </>
      )}
    </section>
  )
}
