import { useQuery } from '@tanstack/react-query'
import { Link } from 'react-router'
import { fetchDayReplayCompare } from '../api/reportsApi'
import { actualLine, gapR, hypotheticalLine } from '../lib/replayLearning'
import { OPENS_CLASS, useOpenOnClick } from '../hooks/useOpenOnClick'
import { tradePath } from '../lib/trades'
import { formatR, rTone } from '../lib/whatIf'

/**
 * Actual vs "if left to run" (R17, U09): each plan of the day next to the trade it led to, so the
 * trader sees where managing the trade helped or hurt. R is measured from the plan's stop, before
 * fees, so it is a guide rather than the account result.
 */
export function PlanComparisonSection({ symbol, date }: { symbol: string; date: string }) {
  const openOnClick = useOpenOnClick()
  const rows = useQuery({
    queryKey: ['reports', 'day-replay', symbol, date, 'compare'],
    queryFn: () => fetchDayReplayCompare(symbol, date),
    staleTime: 300_000,
  })
  if (rows.isPending) return null
  if (rows.isError) {
    return (
      <p className="text-xs text-rose-300">
        Could not load the comparison:{' '}
        {rows.error instanceof Error ? rows.error.message : 'unknown error'}
      </p>
    )
  }
  if (rows.data.length === 0) return null
  return (
    <section
      aria-label="Actual vs if left to run"
      className="rounded-lg border border-slate-800 bg-slate-900 p-3"
    >
      <h2 className="card-title">What happened vs if left to run</h2>
      <p className="mb-2 text-xs text-slate-400">
        1 R = the plan's risk, before fees. "Difference" is the real trade minus leaving the plan
        alone.
      </p>
      <table className="w-full text-left text-xs">
        <thead className="text-slate-400">
          <tr>
            <th className="py-1 font-normal">Plan</th>
            <th className="py-1 font-normal">What happened</th>
            <th className="py-1 font-normal">If left to run</th>
            <th className="py-1 text-right font-normal">Difference</th>
          </tr>
        </thead>
        <tbody className="divide-y divide-slate-800 text-slate-200">
          {rows.data.map((row) => {
            const gap = gapR(row)
            return (
              <tr
                key={row.planId}
                className={row.tradeId == null ? '' : OPENS_CLASS}
                {...(row.tradeId == null ? {} : openOnClick(tradePath(row.tradeId)))}
              >
                <td className="py-1">
                  {row.direction === 'LONG' ? 'Buy' : 'Sell'} #{row.planId}
                </td>
                <td className={`py-1 ${rTone(row.actualR)}`}>
                  {row.tradeId == null ? (
                    actualLine(row)
                  ) : (
                    <Link to={tradePath(row.tradeId)} className="hover:underline">
                      {actualLine(row)}
                    </Link>
                  )}
                </td>
                <td className={`py-1 ${rTone(row.hypotheticalR)}`}>{hypotheticalLine(row)}</td>
                <td className={`py-1 text-right ${rTone(gap)}`}>
                  {gap == null ? '–' : formatR(gap)}
                </td>
              </tr>
            )
          })}
        </tbody>
      </table>
    </section>
  )
}
