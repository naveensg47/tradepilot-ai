import { useState } from 'react'
import type { RecordSource, StrategyRecord, TradingStyle } from '../api/researchTypes'
import type { AccountChoice } from '../hooks/useAccountChoice'
import { AccountPicker } from './AccountPicker'
import { assetName } from '../lib/decisions'
import { formatSignedUsd, moneyTone, wonShare } from '../lib/money'
import { SMALL_REPORT_SAMPLE } from '../lib/reports'
import { STYLE_LABELS } from '../lib/research'
import { sumRecords, wonLine } from '../lib/strategySlots'

/** Rows shown before "Show all". */
const SHORT_LIST = 5

/** Who found the trades, in plain words. */
const SOURCE_LABELS: Readonly<Record<RecordSource, string>> = {
  AI: "The AI's own idea",
  ADOPTED: 'Your strategy',
  FIXED_RULE: 'Fixed rule',
}

/**
 * How often each strategy won in our own closed trades of one trade type, never in backtests
 * (ADR-0139 amendment 1). Most money first: a high win rate alone can still lose money.
 */
export function OwnTradeRecord({
  style,
  records,
  choice,
}: {
  style: TradingStyle
  records: readonly StrategyRecord[]
  choice: AccountChoice
}) {
  const [all, setAll] = useState(false)
  const mine = records.filter((r) => r.style === style)
  const total = sumRecords(mine)
  const type = STYLE_LABELS[style].toLowerCase()
  const on = choice.account
    ? choice.account === 'LIVE'
      ? ' with real money'
      : ' on the testnet'
    : ''
  // Old trades without a type fit no tab, so say that they are missing instead of hiding it.
  const untyped = sumRecords(records.filter((r) => r.style === null)).trades
  return (
    <section
      aria-labelledby="own-trades"
      className="space-y-3 rounded-xl border border-slate-800 p-4"
    >
      <div>
        <h2 id="own-trades" className="text-lg font-semibold">
          What worked in our own trades
        </h2>
        <div className="my-2">
          <AccountPicker choice={choice} />
        </div>
        {total.trades === 0 ? (
          <p className="text-sm text-slate-400">
            No closed {type} trades{on} yet.
          </p>
        ) : (
          <p className="text-sm text-slate-300">
            {STYLE_LABELS[style]} trades: {wonLine(total)},{' '}
            <span className={moneyTone(total.pnl)}>{formatSignedUsd(total.pnl)}</span> after fees,
            since the first trade.
          </p>
        )}
      </div>
      {mine.length > 0 && (
        <table className="w-full max-w-3xl text-sm">
          <thead className="text-left text-xs text-slate-400">
            <tr>
              <th className="py-1 font-normal">Strategy</th>
              <th className="py-1 text-right font-normal">Trades won</th>
              <th className="py-1 text-right font-normal">After fees</th>
            </tr>
          </thead>
          <tbody>
            {(all ? mine : mine.slice(0, SHORT_LIST)).map((r, i) => (
              <RecordRow key={i} record={r} />
            ))}
          </tbody>
        </table>
      )}
      {mine.length > SHORT_LIST && (
        <button
          type="button"
          onClick={() => setAll(!all)}
          className="text-sm text-indigo-300 hover:text-indigo-200"
        >
          {all ? 'Show fewer' : `Show all ${mine.length}`}
        </button>
      )}
      {mine.some((r) => r.trades < SMALL_REPORT_SAMPLE) && (
        <p className="text-xs text-slate-400">
          Grey percentages rest on fewer than {SMALL_REPORT_SAMPLE} trades, so luck can explain
          them.
        </p>
      )}
      {untyped > 0 && (
        <p className="text-xs text-slate-400">
          {untyped} older {untyped === 1 ? 'trade has' : 'trades have'} no trade type and{' '}
          {untyped === 1 ? 'is' : 'are'} not in any tab.
        </p>
      )}
    </section>
  )
}

/** One strategy on one market. */
function RecordRow({ record: r }: { record: StrategyRecord }) {
  const enough = r.trades >= SMALL_REPORT_SAMPLE
  return (
    <tr className="border-t border-slate-800 align-top">
      <td className="py-2 pr-3 font-medium text-slate-100">
        {r.name}
        <span className="block text-xs font-normal text-slate-400">
          {assetName(r.symbol)} · {SOURCE_LABELS[r.source]}
        </span>
      </td>
      <td className="py-2 text-right tabular-nums">
        <span className={`font-semibold ${enough ? 'text-slate-100' : 'text-slate-400'}`}>
          {wonShare({ count: r.trades, wins: r.wins })}
        </span>
        <span className="block text-xs text-slate-400">
          {r.wins} of {r.trades}
        </span>
      </td>
      <td className={`py-2 pl-3 text-right tabular-nums ${moneyTone(r.pnl)}`}>
        {formatSignedUsd(r.pnl)}
      </td>
    </tr>
  )
}
