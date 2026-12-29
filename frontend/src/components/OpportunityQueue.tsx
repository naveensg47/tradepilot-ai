import { prepareEntry } from '../lib/entryPreparation'
import { MixBar } from './Workspace'
import { planEconomics } from '../lib/planEconomics'
import { useState } from 'react'
import { Link } from 'react-router'
import type { ReadyTrade } from '../api/insightsTypes'
import type { InstrumentInfo } from '../api/types'
import type { LivePrices } from '../hooks/useLivePrices'
import { useNow } from '../hooks/useNow'
import { OPENS_CLASS, useOpenOnClick } from '../hooks/useOpenOnClick'
import { assetName } from '../lib/decisions'
import { formatAge, formatTimeLeft, formatPriceToTick } from '../lib/format'
import { observePlan } from '../lib/planObservation'
import { PlanDetails, PlanSnapshot } from './PlanWatch'
import { SideBadge } from './SideBadge'
import { StrategyLine } from './StrategyLine'

/**
 * The AI's waiting trades. A click on one opens its chart, where its lines are drawn: it has no page of
 * its own before an order is sent (ADR-0171).
 */
export function OpportunityQueue({
  plans,
  live,
  updatedAt,
  instruments,
}: {
  plans: ReadyTrade[]
  live: LivePrices
  updatedAt: number
  instruments: Readonly<Record<string, InstrumentInfo>>
}) {
  const now = useNow()
  const openOnClick = useOpenOnClick()
  const [compact, setCompact] = useState(false)
  const [selected, setSelected] = useState<number | null>(null)
  const [order, setOrder] = useState('original')
  if (!Number.isFinite(updatedAt) || now - updatedAt > 60000 || updatedAt > now + 1000)
    return <p className="text-amber-300">Waiting plans out of date</p>
  const rows = plans.map((trade) => {
    const observation = observePlan(trade, live, now)
    return {
      trade,
      observation,
      preparation: order === 'prepare' ? prepareEntry(trade, live, now) : null,
      math: planEconomics(trade, observation),
    }
  })
  if (order !== 'original') {
    const rank = ({ trade, observation, math, preparation }: (typeof rows)[number]) => {
      if (order === 'prepare')
        return observation.warning || observation.expired
          ? -Infinity
          : preparation?.score != null
            ? -preparation.score
            : Infinity
      if (order === 'economics')
        return math && !math.belowFloor && math.stressed > 0 ? -math.stressed : Infinity
      if (order === 'nearest') return observation.distancePct ?? Infinity
      const expiry = Date.parse(trade.expiresAt)
      return expiry > now ? expiry : Infinity
    }
    rows.sort((a, b) => rank(a) - rank(b))
  }
  const alerts = rows.filter((r) => r.observation.warning || r.observation.expired).length
  const fresh = rows.filter((r) => r.observation.distancePct != null).length
  return (
    <>
      <div className="flex flex-wrap items-center justify-between gap-2 text-xs text-slate-400">
        <p>Updated {formatAge(new Date(updatedAt).toISOString(), now)} · Subject to risk checks</p>
        <button
          type="button"
          aria-pressed={compact}
          onClick={() => setCompact(!compact)}
          className="rounded border border-slate-700 px-2 py-1.5 text-slate-200 aria-pressed:border-cyan-500 aria-pressed:text-cyan-200"
        >
          Compare levels
        </button>
        <select
          aria-label="Sort waiting plans"
          className="rounded border border-slate-700 bg-slate-950 p-1.5 text-slate-200"
          value={order}
          onChange={(e) => setOrder(e.target.value)}
        >
          <option value="economics">Best reward after costs</option>
          <option value="prepare">Easiest to enter</option>
          <option value="original">Default order</option>
          <option value="nearest">Closest to trigger</option>
          <option value="expiry">Expires first</option>
        </select>
      </div>
      {order === 'economics' && (
        <p className="mt-2 text-xs text-slate-400">
          At trigger, fixed TP1 and stop. Ranked by reward relative to risk after 1.5× configured
          round-trip cost. Only fresh, unreached plans with positive stressed reward meeting the
          supplied target floor rank. Others follow in original order. This does not estimate win
          probability or change execution.
        </p>
      )}
      {order === 'prepare' && (
        <p className="mt-2 text-xs text-slate-400">
          Status alerts first, then positive net R after one current spread of adverse fill and 1.5×
          configured costs. Fixed stop and TP1. Checks chase and target floor. Pace since arming
          uses the latest sampled price. This scenario is not a fill forecast or approval.
        </p>
      )}
      {order === 'nearest' && (
        <p className="mt-2 text-xs text-slate-400">
          Gap as a percentage of trigger price. Only fresh, unreached levels are ranked. Other plans
          follow.
        </p>
      )}
      {alerts > 0 && (
        <MixBar
          label="Plan observations"
          items={[
            { title: 'On track', count: fresh, color: '#aabaff' },
            { title: 'Needs a look', count: alerts, color: '#ffcb78' },
            { title: 'Other', count: rows.length - alerts - fresh, color: '#8694ae' },
          ]}
        />
      )}
      <ul aria-label="Waiting plans" className="@container mt-3 divide-y divide-slate-800">
        {rows.map(({ trade: r, observation, math, preparation }) => (
          <li
            key={r.id}
            className={`-mx-2 rounded px-2 py-3 text-sm ${OPENS_CLASS}`}
            {...openOnClick(`/markets/${r.symbol}`)}
          >
            <div className="flex flex-wrap items-center gap-2">
              <SideBadge sell={r.direction === 'SHORT'} />
              <Link className="font-semibold hover:underline" to={`/markets/${r.symbol}`}>
                {assetName(r.symbol)}
              </Link>
              <span className="ml-auto font-mono text-xs text-slate-300">
                Confidence {r.conviction}/5
              </span>
            </div>
            <StrategyLine strategy={r.strategy} small className="mt-1" />
            {order === 'prepare' && (
              <div className="my-2 rounded-lg bg-slate-950 p-3 text-xs tabular-nums">
                {preparation ? (
                  <>
                    <p>
                      To reach by expiry · {Number(preparation.pace.toPrecision(3))} pts/min needed
                    </p>
                    <p>
                      Since arming ·{' '}
                      {preparation.observed == null
                        ? 'unavailable'
                        : Number(preparation.observed.toPrecision(3)) + ' pts/min toward trigger'}
                    </p>
                    <p className={preparation.reason ? 'text-amber-200' : 'text-cyan-200'}>
                      {preparation.reason ??
                        'Stress scenario · ' + preparation.score?.toFixed(2) + ' R'}
                    </p>
                  </>
                ) : (
                  <p>Preparation unavailable · {observation.message}</p>
                )}
              </div>
            )}
            {order === 'economics' && (
              <div className="mt-2 border-l-2 border-slate-700 pl-2 text-xs tabular-nums">
                {math ? (
                  <>
                    <p>
                      Configured {math.normal.toFixed(2)} R ·{' '}
                      <strong className="text-cyan-200">
                        Stressed {math.stressed.toFixed(2)} R
                      </strong>
                    </p>
                    <p className="text-slate-400">
                      {math.belowFloor
                        ? 'Unranked · below target floor'
                        : math.stressed <= 0
                          ? 'Unranked · costs consume TP1'
                          : math.margin < 0
                            ? 'Better fill needed for 1:1'
                            : 'Adverse fill room to 1:1'}
                      {!math.belowFloor &&
                        math.stressed > 0 &&
                        ' · ' + Number(Math.abs(math.margin).toPrecision(5)) + ' pts at 1.5× cost'}
                    </p>
                  </>
                ) : (
                  <p className="text-slate-400">Unranked · trigger comparison unavailable</p>
                )}
              </div>
            )}
            {compact && (
              <>
                {selected !== r.id && !observation.expired && (
                  <dl className="mt-2 grid grid-cols-3 gap-x-2 gap-y-1 rounded bg-slate-950 p-2 text-xs tabular-nums @min-[34rem]:grid-cols-6">
                    {[
                      [
                        'Trigger',
                        (r.context?.triggerSense === 'AT_OR_ABOVE'
                          ? '≥ '
                          : r.context?.triggerSense === 'AT_OR_BELOW'
                            ? '≤ '
                            : '') +
                          formatPriceToTick(r.triggerPrice, instruments[r.symbol]?.tickSize),
                      ],
                      ['Stop', formatPriceToTick(r.stopPrice, instruments[r.symbol]?.tickSize)],
                      ['TP1', formatPriceToTick(r.target1, instruments[r.symbol]?.tickSize)],
                      [
                        'Gap',
                        observation.distancePct == null
                          ? '—'
                          : observation.distancePct < 0.001
                            ? '<0.001%'
                            : observation.distancePct.toFixed(3) + '%',
                      ],
                      ['Est. net R', r.context?.netRiskReward ?? '—'],
                      [
                        'Expires',
                        Number.isFinite(Date.parse(r.expiresAt))
                          ? formatTimeLeft(r.expiresAt, now)
                          : '—',
                      ],
                    ].map(([label, value]) => (
                      <div key={label}>
                        <dt className="text-slate-400">{label}</dt>
                        <dd className="break-all font-mono text-slate-100">{value}</dd>
                      </div>
                    ))}
                  </dl>
                )}
                <div className="mt-1 flex flex-wrap items-center justify-between gap-1 text-xs">
                  {selected !== r.id && (
                    <span
                      className={
                        observation.distancePct == null ? 'text-amber-300' : 'text-slate-300'
                      }
                    >
                      {observation.message}
                    </span>
                  )}
                  <button
                    type="button"
                    className="py-1 text-cyan-300 hover:underline"
                    aria-label={'Inspect ' + r.symbol + ' plan ' + r.id}
                    aria-expanded={selected === r.id}
                    onClick={() => setSelected(selected === r.id ? null : r.id)}
                  >
                    {selected === r.id ? 'Collapse' : 'Inspect'}
                  </button>
                </div>
              </>
            )}
            {(!compact || selected === r.id) && (
              <>
                <PlanSnapshot
                  trade={r}
                  now={now}
                  observation={observation}
                  tick={instruments[r.symbol]?.tickSize}
                />
                <p className="mt-2 text-xs text-slate-300">{r.reason}</p>
                <PlanDetails trade={r} />
              </>
            )}
          </li>
        ))}
      </ul>
    </>
  )
}
