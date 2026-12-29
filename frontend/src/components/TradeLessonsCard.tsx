import { useState } from 'react'
import { Link } from 'react-router'
import { useTradeReviews } from '../hooks/useTradeReviews'
import { OPENS_CLASS, useOpenOnClick } from '../hooks/useOpenOnClick'
import { useNow } from '../hooks/useNow'
import { assetName } from '../lib/decisions'
import { formatAge } from '../lib/format'
import { formatSignedUsd, moneyTone } from '../lib/money'
import { tradePath } from '../lib/trades'
import { RealMoneyBadge } from './RealMoneyBadge'
import { SectionHeader } from './SectionHeader'
import { SideBadge } from './SideBadge'
import { TradeReviewNote } from './TradeReviewNote'

/** Reviews shown before the list is opened. */
const SHOWN = 2

/** Reviews shown at most; older ones stay with their trade in the table. */
const MOST = 20

/**
 * "What the autopilot learned" (ADR-0135): what keeps repeating over many closed trades first,
 * because one trade proves little, then the newest reviews.
 */
export function TradeLessonsCard() {
  const now = useNow(60_000)
  const openOnClick = useOpenOnClick()
  const [all, setAll] = useState(false)
  const { data, isPending, error } = useTradeReviews()
  const reviews = data?.reviews ?? []
  return (
    <section aria-label="What the autopilot learned" className="surface space-y-4 p-5">
      <SectionHeader
        icon="target"
        title="What the autopilot learned"
        subtitle="A review after every closed trade. The AI reads these before its next trades."
      />
      {isPending && <p className="text-sm text-slate-400">Loading…</p>}
      {error && <p className="text-sm text-rose-300">Could not load the trade reviews.</p>}
      {data && !data.enabled && (
        <p className="text-sm text-slate-400">Switched off. No new reviews are written.</p>
      )}
      {data?.enabled && reviews.length === 0 && (
        <p className="text-sm text-slate-400">
          No reviews yet. The first one comes a minute or two after the next trade closes.
        </p>
      )}
      {data && reviews.length > 0 && (
        <div>
          <h3 className="text-sm font-medium text-slate-200">Keeps repeating</h3>
          {data.patterns.length === 0 ? (
            <p className="mt-1 text-sm text-slate-400">
              Nothing yet. Something is named here once it happened three times in {data.days} days.
            </p>
          ) : (
            <ul className="mt-1 space-y-1 text-sm text-slate-300">
              {data.patterns.map((p) => (
                <li key={p.symbol + p.text}>
                  <span className="font-medium text-slate-100">{assetName(p.symbol)}:</span>{' '}
                  {p.text}
                </li>
              ))}
            </ul>
          )}
        </div>
      )}
      {reviews.length > 0 && (
        <ul className="divide-y divide-slate-800 border-t border-slate-800">
          {reviews.slice(0, all ? MOST : SHOWN).map((r) => (
            <li
              key={r.tradeId}
              className={`-mx-2 space-y-2 rounded px-2 py-3 ${OPENS_CLASS}`}
              {...openOnClick(tradePath(r.tradeId))}
            >
              <p className="flex flex-wrap items-center gap-2 text-sm">
                <SideBadge sell={r.direction === 'SHORT'} />
                <Link to={tradePath(r.tradeId)} className="font-medium hover:underline">
                  {assetName(r.symbol)}
                </Link>
                <RealMoneyBadge venue={r.venue} />
                <span className={`font-semibold tabular-nums ${moneyTone(Number(r.pnl))}`}>
                  {formatSignedUsd(Number(r.pnl))}
                </span>
                <span className="ml-auto text-xs text-slate-500">{formatAge(r.closedAt, now)}</span>
              </p>
              <TradeReviewNote review={r} />
            </li>
          ))}
        </ul>
      )}
      {reviews.length > SHOWN && (
        <button
          type="button"
          onClick={() => setAll(!all)}
          className="text-xs text-sky-300 hover:underline"
        >
          {all ? 'Show fewer' : `Show ${Math.min(reviews.length, MOST) - SHOWN} more`}
        </button>
      )}
    </section>
  )
}
