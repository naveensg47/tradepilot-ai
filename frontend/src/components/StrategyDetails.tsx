import type { SearchWindow, SliceStats } from '../api/researchTypes'
import { formatNumber } from '../lib/format'
import {
  byMarketLine,
  playbookVersusSingle,
  signedRValue,
  sliceSentence,
  tradesPerWeek,
} from '../lib/research'
import type { FoundStrategy } from '../lib/strategySlots'
import type { CandidateResult } from '../api/researchTypes'
import { RCurveChart } from './RCurveChart'
import { RobustnessChecks } from './RobustnessChecks'

/** Props of {@link StrategyDetails}. */
interface StrategyDetailsProps {
  found: FoundStrategy
  /** Every single strategy of the search, to compare a playbook with. */
  candidates: CandidateResult[]
  window: SearchWindow | undefined
  /** What a strategy trade risks now, percent of the balance; null while unknown. */
  riskPct: number | null
}

/** The numbers behind a found strategy, closed until asked for: curve, table and checks. */
export function StrategyDetails({ found, candidates, window, riskPct }: StrategyDetailsProps) {
  const { item, playbook, single } = found
  const versus = playbook && playbookVersusSingle(playbook, candidates)
  const markets = single && byMarketLine(single.byRegime)
  return (
    <details>
      <summary className="cursor-pointer text-sm text-slate-300">All the numbers</summary>
      <div className="mt-3 space-y-3 text-sm">
        {window && <RCurveChart points={item.curve} split={window.split} />}
        <div className="overflow-x-auto">
          <table className="w-full text-left text-xs text-slate-300">
            <thead className="text-slate-500">
              <tr>
                <th className="py-1 font-normal">Months</th>
                <th className="font-normal">Trades</th>
                <th className="font-normal">Won</th>
                <th className="font-normal">Per trade</th>
                <th className="font-normal">Total</th>
                <th className="font-normal">Worst dip</th>
              </tr>
            </thead>
            <tbody>
              <StatsRow label="Chosen on (older)" s={item.training} />
              <StatsRow label="Never seen (newer)" s={item.unseen} />
              <StatsRow label="Last 90 days" s={item.recent} />
            </tbody>
          </table>
        </div>
        <p className="text-xs text-slate-400">
          Never-seen months: {sliceSentence(item.unseen, riskPct)} Profitable in{' '}
          {item.profitableQuarters} of {item.quarters} quarters.
          {window
            ? ` About ${tradesPerWeek(item.unseen.trades, window.split, window.to)} trades a week.`
            : ''}
          {playbook ? ' Both strategies were replayed together, one trade at a time.' : ''}
        </p>
        {versus && <p className="text-xs text-slate-400">{versus}</p>}
        {markets && (
          <p className="text-xs text-slate-400">
            By kind of market, over the whole history: {markets}. It never trades when the market is
            choppy.
          </p>
        )}
        {item.robustness && <RobustnessChecks report={item.robustness} />}
      </div>
    </details>
  )
}

/** One row of the details table. */
function StatsRow({ label, s }: { label: string; s: SliceStats }) {
  return (
    <tr className="border-t border-slate-800">
      <td className="py-1">{label}</td>
      <td>{s.trades}</td>
      <td>{s.trades ? `${formatNumber(s.winRatePct, 0)}%` : '-'}</td>
      <td>{s.trades ? signedRValue(s.avgR) : '-'}</td>
      <td className={s.totalR >= 0 ? 'text-emerald-300' : 'text-rose-300'}>
        {s.trades ? signedRValue(s.totalR) : '-'}
      </td>
      <td>{s.trades ? `-${formatNumber(s.maxDrawdownR, 1)}R` : '-'}</td>
    </tr>
  )
}
