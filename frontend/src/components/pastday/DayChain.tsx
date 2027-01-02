import { useState } from 'react'
import type { PastDayChains } from '../../api/pastDayTypes'
import {
  chainAt,
  firstChain,
  heldOptions,
  optionDay,
  optionName,
  type ChainQuote,
  type DayPosition,
  type HeldOption,
} from '../../lib/dayDesk'
import { clockText } from '../../lib/dayReplay'
import { indexPrice, premium, signedPct, tradingDay } from '../../lib/indexes'
import { moneyTone } from '../../lib/money'
import { PriceLine } from './PriceLine'

/**
 * The option chain of a past day at the clock's time (ADR-0213), with the options of the open trades
 * marked. Choosing a price shows how that option moved so far.
 *
 * @param positions the trades on the page
 */
export function DayChain({
  chains,
  positions,
  clock,
  zone,
}: {
  chains: PastDayChains
  positions: readonly DayPosition[]
  clock: number
  zone: string
}) {
  const [expiry, setExpiry] = useState<string | null>(null)
  const [pick, setPick] = useState<Pick<HeldOption, 'strike' | 'kind'> | null>(null)
  const chain = chains.chains.find((c) => c.expiry === expiry) ?? firstChain(chains, positions)
  const now = chain && chainAt(chain, clock)
  if (!chain || !now) return <p className="text-sm text-slate-400">No option prices yet.</p>
  const held = heldOptions(positions, chain.expiry)
  const near = now.rows.find((r) => r.near)!.strike
  const chosen = pick ?? held[0] ?? { strike: near, kind: 'CE' as const }
  const prices = optionDay(chain, chosen, clock)
  const first = prices[0]
  const last = prices.at(-1)
  const cell = (strike: number, kind: 'CE' | 'PE', quote: ChainQuote) => (
    <Quote
      name={optionName({ strike, kind })}
      quote={quote}
      held={held.find((h) => h.strike === strike && h.kind === kind)}
      chosen={chosen.strike === strike && chosen.kind === kind}
      onPick={() => setPick({ strike, kind })}
    />
  )
  return (
    <div className="space-y-3 text-sm tabular-nums">
      <div className="flex flex-wrap items-center justify-between gap-2 text-xs text-slate-400">
        {chains.chains.length > 1 ? (
          <div role="group" aria-label="Expiry" className="segments">
            {chains.chains.map((c) => (
              <button
                key={c.expiry}
                type="button"
                aria-pressed={c === chain}
                onClick={() => setExpiry(c.expiry)}
              >
                {tradingDay(c.expiry)}
              </button>
            ))}
          </div>
        ) : (
          <span>Options end {tradingDay(chain.expiry)}</span>
        )}
        <span>
          {indexPrice(now.spot)} at {clockText(now.at, zone)}
        </span>
      </div>
      <table className="w-full table-fixed">
        <thead className="text-xs text-slate-400">
          <tr>
            <th className="pb-1 text-right font-normal">Call (CE)</th>
            <th className="w-20 pb-1 text-center font-normal">Strike</th>
            <th className="pb-1 text-left font-normal">Put (PE)</th>
          </tr>
        </thead>
        <tbody>
          {now.rows.map((r) => (
            <tr
              key={r.strike}
              className={`border-t border-slate-800 ${r.near ? 'bg-slate-800/70' : ''}`}
            >
              <td className="py-0.5 text-right">{cell(r.strike, 'CE', r.call)}</td>
              <td className="text-center font-medium text-slate-200">
                {indexPrice(r.strike)}
                {r.near && <span className="sr-only"> nearest to the price</span>}
              </td>
              <td className="py-0.5 text-left">{cell(r.strike, 'PE', r.put)}</td>
            </tr>
          ))}
        </tbody>
      </table>
      {first !== undefined && last !== undefined && (
        <section aria-label="Chosen option" className="rounded-lg border border-slate-800 p-3">
          <div className="flex items-baseline justify-between gap-2">
            <span className="font-medium text-slate-100">{optionName(chosen)}</span>
            <span>
              {premium(last)}{' '}
              <span className={`text-xs ${moneyTone(last - first)}`}>
                {signedPct(((last - first) / Math.max(first, 0.05)) * 100)} since the open
              </span>
            </span>
          </div>
          <PriceLine
            prices={prices}
            base={first}
            tone={moneyTone(last - first)}
            label={`Price of ${optionName(chosen)} today`}
            className="mt-2 h-16 w-full"
          />
          <p className="mt-1 text-xs text-slate-400">
            Low {premium(Math.min(...prices))}, high {premium(Math.max(...prices))}. One lot of{' '}
            {chains.lot} costs about {`₹${Math.round(last * chains.lot).toLocaleString('en-IN')}`}.
          </p>
        </section>
      )}
      <p className="text-xs text-slate-400">
        {chains.estimated && (
          <>
            <span className="mr-1 rounded bg-amber-500/15 px-1.5 py-0.5 font-medium text-amber-200">
              Estimated
            </span>
            Worked out from the index and India VIX, not traded prices.{' '}
          </>
        )}
        Percentages compare with the close of the day before. B and S mark what is held.
      </p>
    </div>
  )
}

/** A whole percentage with a sign; the chain has no room for decimals. */
function wholePct(value: number): string {
  const whole = Math.round(value)
  return `${whole > 0 ? '+' : whole < 0 ? '−' : ''}${Math.abs(whole)}%`
}

/** One price of the chain, which opens that option below. */
function Quote({
  name,
  quote,
  held,
  chosen,
  onPick,
}: {
  name: string
  quote: ChainQuote
  held: HeldOption | undefined
  chosen: boolean
  onPick: () => void
}) {
  return (
    <button
      type="button"
      aria-pressed={chosen}
      aria-label={`${name}${held ? (held.side === 'BUY' ? ', bought' : ', sold') : ''}`}
      onClick={onPick}
      className={`inline-flex items-baseline gap-1.5 rounded px-1.5 py-1 hover:bg-slate-700 ${
        chosen ? 'bg-sky-500/20' : ''
      }`}
    >
      {held && (
        <span
          className={`rounded px-1 text-[10px] font-bold ${
            held.side === 'BUY' ? 'bg-sky-500/30 text-sky-100' : 'bg-amber-500/30 text-amber-100'
          }`}
        >
          {held.side === 'BUY' ? 'B' : 'S'}
        </span>
      )}
      <span className="text-slate-100">{quote.price.toFixed(1)}</span>
      {quote.changePct != null && (
        <span className={`text-[11px] ${moneyTone(quote.changePct)}`}>
          {wholePct(quote.changePct)}
        </span>
      )}
    </button>
  )
}
