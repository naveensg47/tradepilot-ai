import { useState } from 'react'
import type { IndexOptionChain, IndexStrike } from '../api/indexesTypes'
import { MarketSwitch } from '../components/indexes/MarketSwitch'
import { LoadError, Notice } from '../components/indexes/Notice'
import { WorkspaceTitle } from '../components/Workspace'
import { useIndexMarket } from '../hooks/useIndexMarket'
import { useOptionChain } from '../hooks/useIndexes'
import { formatWhen } from '../lib/format'
import {
  indexName,
  indexPrice,
  nearestStrike,
  optionCost,
  premium,
  rupees,
  signedIndexPoints,
  tradingDay,
  usualDayMove,
} from '../lib/indexes'

/** One option the trader looks at. */
interface Pick {
  strike: number
  kind: 'CE' | 'PE'
}

/**
 * Options of the Zerodha account (/zerodha/options, ADR-0199): calls and puts near the price for the
 * next expiry, and for the chosen one what a lot costs, loses a day and needs to break even.
 */
export function IndexOptionsPage() {
  const [market, setMarket] = useIndexMarket()
  const chain = useOptionChain(market)
  return (
    <div className="space-y-4">
      <WorkspaceTitle area="Zerodha" title="Options">
        <MarketSwitch value={market} onChange={setMarket} />
      </WorkspaceTitle>
      {chain.isPending && <p className="text-slate-400">Loading…</p>}
      {chain.isError && !chain.data && <LoadError what="the options" />}
      {chain.data && <Chain key={market} chain={chain.data} />}
    </div>
  )
}

/** The chain and the chosen option. */
function Chain({ chain }: { chain: IndexOptionChain }) {
  const [pick, setPick] = useState<Pick | null>(null)
  const near = nearestStrike(chain.strikes, chain.spot)
  if (!near) {
    return <p className="surface p-5 text-sm text-slate-400">No option prices right now.</p>
  }
  const chosen = pick ?? { strike: near.strike, kind: 'CE' as const }
  const both = near.call != null && near.put != null ? near.call + near.put : null
  return (
    <>
      {chain.estimated && (
        <Notice>
          These are worked out from the index price and India VIX, not real quotes. Real prices can
          differ by several percent. They replace these once Kite is connected.
        </Notice>
      )}
      <p className="text-sm text-slate-300 tabular-nums">
        {indexName(chain.market)} {indexPrice(chain.spot)}
        {chain.at && ` at ${formatWhen(chain.at)}`}
        {chain.expiry && ` · options end ${tradingDay(chain.expiry)}`} · one lot is {chain.lotSize}{' '}
        units
        {both != null && ` · options expect a move of about ${indexPrice(both)} points until then`}
      </p>
      <div className="grid items-start gap-4 lg:grid-cols-[minmax(0,1fr)_320px]">
        <section aria-label="Calls and puts" className="surface overflow-x-auto p-4">
          <table className="w-full text-sm tabular-nums">
            <thead className="text-xs text-slate-400">
              <tr>
                <th className="py-1 text-left font-normal">Call loses a day</th>
                <th className="py-1 text-right font-normal">Call</th>
                <th className="px-4 py-1 text-center font-normal">Strike</th>
                <th className="py-1 text-left font-normal">Put</th>
                <th className="py-1 text-right font-normal">Put loses a day</th>
              </tr>
            </thead>
            <tbody>
              {chain.strikes.map((s) => (
                <tr
                  key={s.strike}
                  className={`border-t border-slate-800 ${s === near ? 'bg-slate-800/60' : ''}`}
                >
                  <td className="py-1.5 text-left text-slate-400">{loss(s.callDayLoss)}</td>
                  <td className="py-1.5 text-right">
                    <PriceButton strike={s} kind="CE" chosen={chosen} onPick={setPick} />
                  </td>
                  <td className="px-4 py-1.5 text-center font-semibold">
                    {indexPrice(s.strike)}
                    {s === near && <span className="sr-only"> nearest to the price</span>}
                  </td>
                  <td className="py-1.5 text-left">
                    <PriceButton strike={s} kind="PE" chosen={chosen} onPick={setPick} />
                  </td>
                  <td className="py-1.5 text-right text-slate-400">{loss(s.putDayLoss)}</td>
                </tr>
              ))}
            </tbody>
          </table>
          <p className="mt-3 text-xs text-slate-400">
            Prices are per unit, losses per lot. Choose a price to see what it needs.
          </p>
        </section>
        <Chosen chain={chain} pick={chosen} />
      </div>
    </>
  )
}

/** Rupees a lot loses in a day, or a dash. */
function loss(value: number | null): string {
  return value == null ? '–' : rupees(value)
}

/** One price of the chain, which chooses that option. */
function PriceButton({
  strike,
  kind,
  chosen,
  onPick,
}: {
  strike: IndexStrike
  kind: Pick['kind']
  chosen: Pick
  onPick: (pick: Pick) => void
}) {
  const on = chosen.strike === strike.strike && chosen.kind === kind
  return (
    <button
      type="button"
      aria-pressed={on}
      aria-label={`${indexPrice(strike.strike)} ${kind === 'CE' ? 'call' : 'put'}`}
      onClick={() => onPick({ strike: strike.strike, kind })}
      className={`rounded px-2 py-0.5 font-medium hover:bg-slate-700 ${
        on ? 'bg-sky-500/20 text-sky-200' : ''
      }`}
    >
      {premium(kind === 'CE' ? strike.call : strike.put)}
    </button>
  )
}

/** What buying one lot of the chosen option costs and needs. */
function Chosen({ chain, pick }: { chain: IndexOptionChain; pick: Pick }) {
  const strike = chain.strikes.find((s) => s.strike === pick.strike)
  const call = pick.kind === 'CE'
  const cost = strike
    ? optionCost(pick.strike, call ? strike.call : strike.put, pick.kind, chain.spot, chain.lotSize)
    : null
  const dayLoss = call ? strike?.callDayLoss : strike?.putDayLoss
  const usual = usualDayMove(chain.spot, chain.vix)
  return (
    <section
      aria-label="Chosen option"
      className="surface order-first space-y-3 p-4 text-sm lg:order-none"
    >
      <h2 className="card-title">
        Buying one {indexPrice(pick.strike)} {call ? 'call' : 'put'}
      </h2>
      {!cost ? (
        <p className="text-slate-400">No price for this one right now.</p>
      ) : (
        <>
          <dl className="space-y-2 tabular-nums">
            <Line label="You pay, and can lose" value={rupees(cost.lot)} />
            <Line label="Lost per day by waiting" value={loss(dayLoss ?? null)} />
            <Line label="Break-even at the end" value={indexPrice(cost.breakEven)} />
            <Line
              label={`${indexName(chain.market)} must move`}
              value={`${signedIndexPoints(call ? cost.pointsNeeded : -cost.pointsNeeded)} points`}
            />
          </dl>
          <p className="text-xs text-slate-400">
            Before charges.
            {usual != null &&
              cost.pointsNeeded > 0 &&
              ` That is ${(cost.pointsNeeded / usual).toFixed(1)} usual days’ moves in one direction.`}
          </p>
        </>
      )}
    </section>
  )
}

/** One line of the cost. */
function Line({ label, value }: { label: string; value: string }) {
  return (
    <div className="flex items-baseline justify-between gap-3">
      <dt className="text-slate-400">{label}</dt>
      <dd className="font-semibold text-slate-100">{value}</dd>
    </div>
  )
}
