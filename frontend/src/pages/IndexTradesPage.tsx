import { useState } from 'react'
import type { TradeType } from '../api/autopilotTypes'
import type { IndexTypeSummary } from '../api/indexesTypes'
import { LoadError } from '../components/indexes/Notice'
import { TradeRow } from '../components/indexes/TradeRow'
import { PageTabs } from '../components/PageTabs'
import { WorkspaceTitle } from '../components/Workspace'
import { useIndexes, useIndexSummary, useIndexTrades } from '../hooks/useIndexes'
import { ZERODHA_TRADE_TABS } from '../lib/areas'
import { DAILY_AIM, indexPrice, rupees, signedRupees } from '../lib/indexes'
import { moneyTone } from '../lib/money'
import { TRADE_TYPE_LABELS } from '../lib/tradeTypes'

/** Ended trades shown before "Show more". */
const PAGE = 25

/**
 * Paper trades of the Zerodha account (/zerodha/trades, ADR-0197, ADR-0199): all, or one type with
 * the rule that finds them and what that rule did on past prices.
 *
 * @param type the tab; every type when left out
 */
export function IndexTradesPage({ type }: { type?: TradeType }) {
  const trades = useIndexTrades(type ? { type } : {})
  const summary = useIndexSummary()
  const [shown, setShown] = useState(PAGE)
  const rules = summary.data?.types.filter((t) => t.type === type) ?? []
  const live = trades.data?.filter((t) => t.state !== 'CLOSED') ?? []
  const ended = trades.data?.filter((t) => t.state === 'CLOSED') ?? []
  return (
    <div className="max-w-5xl space-y-5">
      <WorkspaceTitle area="Zerodha" title="Paper trades" />
      <PageTabs label="Trade type" tabs={ZERODHA_TRADE_TABS} />
      {type && (
        <p className="text-sm text-slate-400">
          You aim for {DAILY_AIM[type]} a day. A rule trades only when its condition is met, so
          there can be fewer.
        </p>
      )}
      {rules.map((rule) => (
        <Rule key={rule.strategy} rule={rule} />
      ))}
      {type === 'SWING' && <DailyWaits />}
      {trades.isPending && <p className="text-slate-400">Loading…</p>}
      {trades.isError && !trades.data && <LoadError what="the trades" />}
      {trades.data && (
        <>
          <section aria-label="Running and waiting" className="surface p-4">
            <h2 className="card-title mb-2">Running and waiting</h2>
            {live.length === 0 && (
              <p className="text-sm text-slate-400">
                None now. New trades start only while the market is open.
              </p>
            )}
            <ul className="divide-y divide-slate-800/80">
              {live.map((t) => (
                <TradeRow key={t.id} trade={t} />
              ))}
            </ul>
          </section>
          <section aria-label="Ended" className="surface p-4">
            <h2 className="card-title mb-2">Ended</h2>
            {ended.length === 0 && <p className="text-sm text-slate-400">None has ended yet.</p>}
            <ul className="divide-y divide-slate-800/80">
              {ended.slice(0, shown).map((t) => (
                <TradeRow key={t.id} trade={t} />
              ))}
            </ul>
            {ended.length > shown && (
              <button
                type="button"
                onClick={() => setShown(shown + PAGE)}
                className="mt-3 text-sm text-sky-300 hover:underline"
              >
                Show more
              </button>
            )}
          </section>
        </>
      )}
    </div>
  )
}

/** One rule of a trade type: its name, what it made, and what the test on past prices said. */
function Rule({ rule: r }: { rule: IndexTypeSummary }) {
  return (
    <section aria-label={`Rule: ${r.strategy ?? 'none'}`} className="surface space-y-3 p-5 text-sm">
      <h2 className="text-lg font-semibold">
        {r.strategy ?? `No ${TRADE_TYPE_LABELS[r.type].toLowerCase()} rule in use`}
        {r.strategy && !r.on && (
          <span className="ml-2 text-sm font-normal text-slate-400">not in use now</span>
        )}
      </h2>
      <p className="text-slate-300">
        <span className="font-medium text-slate-100">On past prices:</span> {r.pastTest}
      </p>
      <dl className="grid grid-cols-2 gap-3 tabular-nums sm:grid-cols-4">
        <Number
          label="Today"
          value={signedRupees(r.today.netRupees)}
          tone={moneyTone(r.today.netRupees)}
          note={`${r.today.trades} ended, ${r.open} running`}
        />
        <Number
          label="Since the start"
          value={signedRupees(r.total.netRupees)}
          tone={moneyTone(r.total.netRupees)}
          note="after charges"
        />
        <Number
          label="Won"
          value={r.total.trades ? `${Math.round((100 * r.total.won) / r.total.trades)}%` : '–'}
          note={`${r.total.won} of ${r.total.trades}`}
        />
        <Number label="Charges" value={rupees(r.total.chargesRupees)} note="already taken off" />
      </dl>
    </section>
  )
}

/** The prices the daily rule waits for, so an empty swing list explains itself. */
function DailyWaits() {
  const indexes = useIndexes()
  const waits = indexes.data?.markets.filter((m) => m.buyAbove != null && m.sellBelow != null)
  if (!waits?.length) return null
  return (
    <section aria-label="Next daily breakout" className="surface p-4 text-sm">
      <h2 className="card-title mb-2">Next daily breakout</h2>
      <ul className="space-y-1 text-slate-300 tabular-nums">
        {waits.map((m) => (
          <li key={m.key}>
            <span className="font-medium text-slate-100">{m.name}:</span> buy if a day closes above{' '}
            {indexPrice(m.buyAbove)}, sell if it closes below {indexPrice(m.sellBelow)}
          </li>
        ))}
      </ul>
    </section>
  )
}

/** One number with its name and a small note. */
function Number({
  label,
  value,
  note,
  tone = 'text-slate-100',
}: {
  label: string
  value: string
  note: string
  tone?: string
}) {
  return (
    <div>
      <dt className="text-xs text-slate-400">{label}</dt>
      <dd className={`text-lg font-semibold ${tone}`}>{value}</dd>
      <dd className="text-xs text-slate-400">{note}</dd>
    </div>
  )
}
