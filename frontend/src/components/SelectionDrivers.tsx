import { useState } from 'react'
import type { ShadowReview } from '../api/forward'

function delta(points: number, count: number) {
  if (!count) return '—'
  return (points >= 0 ? '+' : '') + points.toFixed(2)
}

export function SelectionDrivers({ trials }: { trials: ShadowReview['trials'] }) {
  const [period, setPeriod] = useState('Recent')
  const [alternatives, setAlternatives] = useState(false)
  const available = trials.filter((t) => t.attribution)
  const current = available.find((t) => t.period === period) ?? available[0]
  if (!current?.attribution) return null
  const rows = alternatives ? current.attribution.alternatives : current.attribution.routes
  return (
    <details>
      <summary className="cursor-pointer text-cyan-200">
        Selection drivers · entries and missed opportunities
      </summary>
      <div className="my-3 flex flex-wrap items-center gap-3">
        <select
          aria-label="Selection period"
          value={current.period}
          onChange={(e) => setPeriod(e.target.value)}
          className="rounded-lg border border-slate-700 bg-slate-950 p-2"
        >
          {available.map((t) => (
            <option key={t.period}>{t.period}</option>
          ))}
        </select>
        <div className="segments flex-wrap">
          <button aria-pressed={!alternatives} onClick={() => setAlternatives(false)}>
            Routes vs sweep
          </button>
          <button aria-pressed={alternatives} onClick={() => setAlternatives(true)}>
            Rejected candidates
          </button>
        </div>
      </div>
      <p>
        {alternatives
          ? 'Each candidate is compared with the frozen choice. Several candidates can share an entry. Do not add these counts. Outranked means eligible but lower ranked.'
          : 'One frozen choice per paired slot. Recheck minutes measure elapsed time to resolution. A confirmed watch stays flat.'}
      </p>
      <p className="my-2">
        Total points = selected minus reference. Positive favors the selection. Better and worse use
        normal costs. Skipped wins and avoided losses count only flat selections against directional
        results.
      </p>
      {!rows.length ? (
        <p role="status">No comparisons available for this view.</p>
      ) : (
        <div
          className="overflow-x-auto"
          role="region"
          aria-label="Selection comparisons"
          tabIndex={0}
        >
          <table className="w-full whitespace-nowrap text-right tabular-nums">
            <thead>
              <tr>
                {[
                  'Choice vs reference',
                  'Reason',
                  'Pairs / missing',
                  'Better / worse',
                  'Skipped wins / avoided losses',
                  'Net Δ',
                  'Stress Δ',
                ].map((s, i) => (
                  <th key={s} scope="col" className={i === 0 ? 'text-left' : 'pl-4'}>
                    {s}
                  </th>
                ))}
              </tr>
            </thead>
            <tbody>
              {rows.map((g) => (
                <tr
                  key={[g.choice, g.reference, g.reason, g.slots].join('/')}
                  className="border-t border-slate-800"
                >
                  <th className="py-2 text-left font-medium" scope="row">
                    {g.choice} vs {g.reference}
                  </th>
                  <td className="pl-4">
                    {g.reason.toLowerCase().replaceAll('_', ' ')}
                    {!alternatives && g.choice === 'RECHECK' ? ' · ' + g.slots * 5 + ' min' : ''}
                  </td>
                  <td>
                    {g.observations} / {g.unavailable}
                  </td>
                  <td>
                    {g.better} / {g.worse}
                  </td>
                  <td>
                    {g.skippedWins} / {g.avoidedLosses}
                  </td>
                  {[g.netDelta, g.stressedDelta].map((value, i) => (
                    <td
                      key={i}
                      className={
                        !g.observations || !value
                          ? ''
                          : value > 0
                            ? 'text-emerald-300'
                            : 'text-rose-300'
                      }
                    >
                      {delta(value, g.observations)}
                    </td>
                  ))}
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
      <p className="mt-2 text-slate-400">
        Shadow observations only. Windows overlap outside hourly samples. Missing results are
        excluded. Small groups can reverse as evidence accumulates.
      </p>
    </details>
  )
}
