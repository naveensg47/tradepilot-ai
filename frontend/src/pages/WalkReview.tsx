import { useState } from 'react'
const files = import.meta.glob<string>('../../../docs/validation/structure-walk/results.csv', {
  query: '?raw',
  import: 'default',
  eager: true,
})
const rows = (Object.values(files)[0] ?? '')
  .trim()
  .split(/\r?\n/)
  .slice(1)
  .map((s) => s.split(','))
export function WalkReview({
  market,
  setMarket,
}: {
  market: string
  setMarket: (value: string) => void
}) {
  const [month, setMonth] = useState('2026-12')
  const sample = rows.filter((r) => r[0] === market)
  const months = sample.filter((r) => r[2] === 'SELECTED').map((r) => r[1])
  const visible = sample.filter((r) => r[1] === month && (r[2] !== 'ARM' || r[3] === 'BENCHMARK'))
  const prior = [...new Set(sample.map((r) => r[1]))].filter((m) => m < month).slice(-2)
  return (
    <section className="desk space-y-3">
      <h2>Champion and challenger · historical simulation</h2>
      <div className="flex flex-wrap gap-3">
        <select
          aria-label="Lab instrument"
          value={market}
          onChange={(e) => setMarket(e.target.value)}
        >
          <option>XAUTUSD</option>
          <option>BTCUSD</option>
        </select>
        <select
          aria-label="Evaluation month"
          value={month}
          onChange={(e) => setMonth(e.target.value)}
        >
          {months.map((m) => (
            <option key={m}>{m}</option>
          ))}
        </select>
      </div>
      {visible.length !== 3 ? (
        <p>Comparison unavailable</p>
      ) : (
        <>
          <p>
            Training · {prior.join(' and ')}. At least 30 stressed trades across both months.
            Selection requires positive stressed R in each. Challenger drops the positivity
            requirement. December ends on the 15th.
          </p>
          {visible.some((r) => r[2] === 'SELECTED' && r[3] === 'FLAT') && (
            <p className="text-amber-200">No eligible strategy · simulation stayed flat.</p>
          )}
          <div className="overflow-x-auto">
            <table className="w-full text-right text-xs whitespace-nowrap">
              <thead>
                <tr>
                  {[
                    'Policy',
                    'Setup',
                    'Trades',
                    'Net R',
                    'Max DD (R)',
                    '1.5× trades',
                    '1.5× net R',
                  ].map((x) => (
                    <th className="p-2" key={x}>
                      {x}
                    </th>
                  ))}
                </tr>
              </thead>
              <tbody>
                {visible.map((r) => (
                  <tr key={r[2]} className="border-t border-slate-700">
                    <th className="p-2 text-cyan-200">{r[2] === 'ARM' ? 'Fixed sweep' : r[2]}</th>
                    <td>{r[3].replaceAll('_', ' ')}</td>
                    {[6, 7, 8, 9, 10].map((i) => (
                      <td key={i} className="p-2">
                        {Number(r[i]).toFixed(i === 6 || i === 9 ? 0 : 2)}
                      </td>
                    ))}
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
          <details>
            <summary className="cursor-pointer text-sky-300">Why this selection?</summary>
            {sample
              .filter((r) => r[1] === month && r[2] === 'ARM' && r[3] !== 'BENCHMARK')
              .map((r) => {
                const history = sample.filter(
                  (x) => prior.includes(x[1]) && x[2] === 'ARM' && x[3] === r[3],
                )
                const n = history.reduce((v, x) => v + Number(x[9]), 0)
                return (
                  <p key={r[3]} className="border-b border-slate-800 py-2 text-xs">
                    {r[3].replaceAll('_', ' ')} · {n} trades ·{' '}
                    {history.map((x) => Number(x[10]).toFixed(2) + ' R').join(' / ')} ·{' '}
                    {n < 30
                      ? 'Sparse'
                      : history.some((x) => Number(x[10]) <= 0)
                        ? 'Nonpositive month'
                        : 'Eligible'}
                  </p>
                )
              })}
          </details>
          <p className="text-xs text-slate-400">
            ADR 0104 · fixed research settings · no deployment or strategy changes.
          </p>
        </>
      )}
    </section>
  )
}
