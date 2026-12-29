import { useQuery } from '@tanstack/react-query'
import { fetchSecondLooks } from '../api/secondLookApi'
import type { SecondLookMarket, SkippedTrade } from '../api/secondLookTypes'
import { useInstruments } from '../hooks/useInstruments'
import { assetName } from '../lib/decisions'
import { formatAge, formatPriceToTick } from '../lib/format'
import { groupLine, savedLine, skippedLine } from '../lib/secondLook'
import { SectionHeader } from './SectionHeader'

/** Skipped trades shown before the list is opened. */
const SHOWN = 3

/**
 * "Second look before entering" (ADR-0134): how often the AI dropped a waiting trade when its price
 * came, how those trades would have ended, and how the ones it let through ended by the same rule.
 */
export function SecondLookCard() {
  const looks = useQuery({
    queryKey: ['insights', 'second-looks'],
    queryFn: fetchSecondLooks,
    refetchInterval: 60_000,
  })
  const view = looks.data
  return (
    <section aria-label="Second look before entering" className="surface space-y-3 p-5">
      <SectionHeader
        icon="question"
        title="Second look before entering"
        subtitle="Is the reason still there when the price comes?"
      />
      {looks.isPending && <p className="text-sm text-slate-400">Loading…</p>}
      {looks.error && <p className="text-sm text-rose-300">Could not load the second looks.</p>}
      {view && !view.enabled && (
        <p className="text-sm text-slate-400">
          Switched off. Waiting trades are entered as soon as the price comes.
        </p>
      )}
      {view?.enabled && view.markets.length === 0 && (
        <p className="text-sm text-slate-400">
          Nothing checked yet. The AI looks again each time the price reaches a waiting trade.
        </p>
      )}
      {view && view.markets.length > 0 && (
        <>
          <div className="space-y-3">
            {view.markets.map((m) => (
              <MarketLooks key={m.symbol} market={m} />
            ))}
          </div>
          {view.skipped.length > 0 && (
            <div>
              <h3 className="text-sm font-medium">Latest skipped trades</h3>
              <ul className="divide-y divide-slate-800">
                {view.skipped.slice(0, SHOWN).map((t) => (
                  <Skipped key={t.id} trade={t} />
                ))}
              </ul>
              {view.skipped.length > SHOWN && (
                <details className="text-sm">
                  <summary className="cursor-pointer text-sky-300">Show more</summary>
                  <ul className="divide-y divide-slate-800">
                    {view.skipped.slice(SHOWN).map((t) => (
                      <Skipped key={t.id} trade={t} />
                    ))}
                  </ul>
                </details>
              )}
            </div>
          )}
          <p className="text-xs text-slate-500">
            Last {view.days} days. Every trade is followed to its first target or its stop, after
            costs, whether it was entered or not. Real trades can end differently.
          </p>
        </>
      )}
    </section>
  )
}

/** One market: entered and skipped side by side, and whether skipping helped. */
function MarketLooks({ market }: { market: SecondLookMarket }) {
  const saved = savedLine(market)
  return (
    <div>
      <div className="flex flex-wrap items-baseline justify-between gap-x-3">
        <h3 className="font-medium">{assetName(market.symbol)}</h3>
        {saved && (
          <span className={`text-sm ${saved.good ? 'text-emerald-300' : 'text-rose-300'}`}>
            {saved.text}
          </span>
        )}
      </div>
      <dl className="mt-1 space-y-0.5 text-sm text-slate-300">
        <div className="flex justify-between gap-2">
          <dt>Entered ({market.entered.total})</dt>
          <dd className="text-slate-400">{groupLine(market.entered)}</dd>
        </div>
        <div className="flex justify-between gap-2">
          <dt>Skipped ({market.skipped.total})</dt>
          <dd className="text-slate-400">{groupLine(market.skipped)}</dd>
        </div>
      </dl>
      <p className="mt-1 text-xs text-slate-500">
        The check takes {market.averageWaitSeconds} s on average.
        {market.unanswered > 0 &&
          ` ${market.unanswered} entered as planned because no answer came in time.`}
      </p>
    </div>
  )
}

/** One skipped trade: what it was, why it was skipped and what it would have done. */
function Skipped({ trade }: { trade: SkippedTrade }) {
  const tick = useInstruments()[trade.symbol]?.tickSize
  const won = trade.points !== null && Number(trade.points) > 0
  return (
    <li className="py-2 text-sm">
      <div className="flex flex-wrap items-baseline justify-between gap-x-3">
        <span className="text-slate-200">
          {trade.direction === 'LONG' ? 'Buy' : 'Sell'} {assetName(trade.symbol)} at{' '}
          <span className="tabular-nums">{formatPriceToTick(trade.entry, tick)}</span>
        </span>
        <span className="text-xs text-slate-500">{formatAge(trade.at)}</span>
      </div>
      <p className="text-slate-400">{trade.reason}</p>
      <p
        className={`text-xs ${
          trade.outcome === null ? 'text-slate-500' : won ? 'text-rose-300' : 'text-emerald-300'
        }`}
      >
        {skippedLine(trade)}
      </p>
    </li>
  )
}
