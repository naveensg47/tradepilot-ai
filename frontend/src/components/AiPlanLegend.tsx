import type { ReactNode } from 'react'
import type { LevelCall, LevelCalls, ReadyTrade } from '../api/insightsTypes'
import { pathSentence, tradeSentence } from '../lib/aiPlan'
import { formatPriceToTick } from '../lib/format'
import { recordLine } from '../lib/levelCalls'

/** Props of {@link AiPlanLegend}. */
interface AiPlanLegendProps {
  /** The newest open call per side, the ones drawn on the chart. */
  calls: readonly LevelCall[]
  /** All level calls, for how often the AI has been right; undefined while unknown. */
  record?: LevelCalls
  /** The waiting trade nearest to the price. */
  trade?: ReadyTrade
  /** How many more trades are waiting. */
  moreTrades: number
  /** The price now; undefined before the first candle. */
  price?: number
  tickSize?: string
  /** True when a part of the plan could not be refreshed and is hidden. */
  unavailable: boolean
  loading: boolean
}

/**
 * The AI's plan in words under the chart (ADR-0124): the price it waits for, where it expects price
 * to go from the next levels, and how often such calls were right. It says what the drawing means
 * on a phone, where the chart has no room for names, and to screen readers.
 */
export function AiPlanLegend({
  calls,
  record,
  trade,
  moreTrades,
  price,
  tickSize,
  unavailable,
  loading,
}: AiPlanLegendProps) {
  const format = (p: string) => formatPriceToTick(p, tickSize)
  const shownCalls = price === undefined ? [] : calls
  const empty = !trade && shownCalls.length === 0
  return (
    <section
      aria-label="AI's plan on the chart"
      className="space-y-1.5 border-t border-slate-800 px-3 py-3 text-sm"
    >
      <h2 className="font-semibold text-slate-100">AI&apos;s plan</h2>
      {unavailable && (
        <p role="alert" className="text-amber-300">
          Part of the plan could not be refreshed, so it is hidden.
        </p>
      )}
      {empty && !unavailable && (
        <p className="text-slate-400">
          {price === undefined
            ? 'The plan shows once the candles have loaded.'
            : loading
              ? 'Loading…'
              : 'No plan right now. The AI makes one when it next reads this market.'}
        </p>
      )}
      <ul className="space-y-1 text-slate-300">
        {trade && (
          <PlanLine up={trade.direction === 'LONG'}>
            {tradeSentence(trade, format)}
            {moreTrades > 0 && ` ${moreTrades} more waiting.`}
          </PlanLine>
        )}
        {price !== undefined &&
          shownCalls.map((c) => (
            <PlanLine key={`${c.decisionId}:${c.side}`} up={Number(c.target) > Number(c.level)}>
              {pathSentence(c, price, format)}
            </PlanLine>
          ))}
      </ul>
      {shownCalls.length > 0 && (
        <p className="text-xs text-slate-400">
          The paths show where price may go, not when. {record && recordLine(record)}
        </p>
      )}
    </section>
  )
}

/** One line of the plan with a green (up) or red (down) dot, the colour used on the chart. */
function PlanLine({ up, children }: { up: boolean; children: ReactNode }) {
  return (
    <li className="flex items-baseline gap-2">
      <span
        aria-hidden
        className={`h-2 w-2 shrink-0 rounded-full ${up ? 'bg-emerald-500' : 'bg-rose-500'}`}
      />
      <span>{children}</span>
    </li>
  )
}
