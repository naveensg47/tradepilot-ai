import { useState } from 'react'
import type { StudyRow } from '../lib/paired'

import { evidence } from '../lib/replayEvidence'
const r = (v: number) => v.toFixed(3) + 'R'
export function ReplayEvidence({ rows }: { rows: (StudyRow | undefined)[] }) {
  const [index, setIndex] = useState(0)
  const row = rows[index]
  const data = row && evidence(row)
  return (
    <section
      aria-label="Trading costs and timing"
      className="mt-4 border-t border-slate-800 pt-4 text-xs tabular-nums"
    >
      <div className="flex flex-wrap items-center justify-between gap-2">
        <h3 className="font-semibold text-sm">Costs and timing</h3>
        <div className="flex rounded-md bg-slate-900 p-1">
          {['Current rule', 'New rule'].map((label, i) => (
            <button
              key={label}
              type="button"
              aria-pressed={index === i}
              onClick={() => setIndex(i)}
              className={`rounded px-2 py-1.5 ${index === i ? 'bg-slate-700 text-cyan-200' : 'text-slate-300'}`}
            >
              {label}
            </button>
          ))}
        </div>
      </div>
      {!data ? (
        <p className="py-3 text-slate-400">Replay details are not available.</p>
      ) : (
        <>
          <p className="mt-2 text-slate-400">
            All closed trades · average per trade, in R (the amount risked)
          </p>
          <dl className="my-2 grid grid-cols-[1fr_auto] gap-y-1 font-mono">
            {(
              [
                ['Before costs', data.gross],
                ['Fees and tax', data.fees],
                ['Spread', data.spread],
                ['Worse fills (incl. stops)', data.slip],
                ['Funding (holding cost)', data.funding],
                ['After costs', data.net],
              ] as const
            ).map(([label, value], i) => (
              <div className="contents" key={label}>
                <dt className="font-sans text-slate-300">{label}</dt>
                <dd className="text-right">{r(i > 0 && i < 5 ? -value || 0 : value)}</dd>
              </div>
            ))}
          </dl>
          <p className="text-slate-400">
            {data.erased} of {data.positive} winners before costs ended flat or losing after costs.
          </p>
          <div className="mt-3 border-t border-slate-800 pt-3">
            <div className="flex flex-wrap justify-between gap-2">
              <strong>If it went in one candle later · 5 min</strong>
              <span className="font-mono">
                {data.delta > 0 ? '+' : ''}
                {r(data.delta)} change
              </span>
            </div>
            <p className="my-2 text-slate-300">
              {data.matched} matched · {data.excluded} excluded · average {r(data.now)} →{' '}
              {r(data.later)}
            </p>
            <div
              aria-hidden="true"
              className="flex h-1.5 overflow-hidden rounded-full bg-slate-600"
            >
              <span
                className="bg-cyan-400"
                style={{ width: (100 * data.better) / data.matched + '%' }}
              />
              <span
                className="bg-orange-400"
                style={{ width: (100 * data.worse) / data.matched + '%' }}
              />
            </div>
            <p className="mt-1">
              <span className="text-cyan-300">{data.better} better</span> ·{' '}
              <span className="text-orange-300">{data.worse} worse</span> · {data.ties} tied
            </p>
            <p className="mt-2 leading-5 text-slate-400">
              Trades are checked one by one and may overlap. A better result can still be a loss.
              This replay does not include how long the AI takes to answer.
            </p>
          </div>
        </>
      )}
    </section>
  )
}
