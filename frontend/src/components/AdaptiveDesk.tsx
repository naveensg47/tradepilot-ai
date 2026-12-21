import type { AdaptiveReview } from '../api/forward'

function points(x: number | null) {
  return x == null ? '—' : x.toFixed(2)
}

export function AdaptiveDesk({
  study: s,
  minimum,
  changes,
}: {
  study: AdaptiveReview
  minimum: number
  changes: number
}) {
  const p = s.paper
  const a = s.supply
  const reasons: Record<string, string> = {
    COST_SHORTFALL: 'Insufficient room after costs',
    FRAGILE: 'Fragile breakout',
    AI_CONFLICT: 'AI conflict',
    SPARSE: 'Too few examples',
    UNRATED: 'No movement estimate',
    WEAK_STRESS: 'Weak after stress',
    ELIGIBLE: 'Eligible',
  }
  return (
    <details className="space-y-3 border-b border-slate-700 pb-3 text-xs text-slate-300">
      <summary className="cursor-pointer text-cyan-200">
        Regime replay · HOLD · {s.blockers.length} flags
      </summary>
      <section className="rounded-lg bg-slate-950 p-3 leading-6" aria-label="Opportunity supply">
        <h4 className="font-semibold text-slate-100">Why the selector waited</h4>
        <p>
          {a.picks} frozen choices · {a.directional} directional · {a.watched} watch ·{' '}
          {a.picks - a.directional - a.watched} pass
        </p>
        {a.candidates > 0 ? (
          <>
            <p>
              {a.candidates} candidates · {a.thin} below the {a.floor}-example minimum · largest
              history {a.maximum}
            </p>
            <ul>
              {Object.entries(a.reasons)
                .sort((x, y) => y[1] - x[1])
                .map(([reason, n]) => (
                  <li key={reason} className="flex items-center justify-between gap-3">
                    <span>{reasons[reason] ?? reason}</span>
                    <span className="flex items-center gap-2">
                      <meter
                        min={0}
                        max={a.candidates}
                        value={n}
                        aria-label={reasons[reason] ?? reason}
                      />
                      {n}
                    </span>
                  </li>
                ))}
            </ul>
            <p>
              Each candidate shows its first failed check or eligibility. Thin history may overlap
              another reason.
            </p>
          </>
        ) : (
          <p>No ranked candidates recorded.</p>
        )}
        <p>
          All loaded choices, including pending observations. One choice can have several
          candidates.
        </p>
      </section>
      <p>
        What if we had skipped a strategy in a market regime after at least {changes} fills lost
        money in total at both normal and higher costs? Only results available by{' '}
        {new Date(s.cutoff * 1000).toLocaleString()} trained this rule. Later outcomes never change
        the rule.
      </p>
      <p>
        Earlier coverage {s.prior} / {s.expectedPrior} · Later coverage {s.recent.pairs} /{' '}
        {s.expectedRecent}
      </p>
      <p className="text-amber-200">
        {s.blockers.length
          ? 'Checks to resolve · ' + s.blockers.join(' · ')
          : 'Rolling checks passed. Independent forward study and owner review still required.'}
      </p>
      <p>
        Each comparison needs {minimum} pairs and {changes} changed results, positive improvement
        over both zero and the original at both costs, and no worse drawdown. Paper also needs{' '}
        {changes} retained signals.
      </p>
      {s.rules.length > 0 && (
        <div className="overflow-x-auto" tabIndex={0} role="region" aria-label="Strategy history">
          <table className="w-full whitespace-nowrap text-right tabular-nums">
            <thead>
              <tr>
                {[
                  'Market and strategy',
                  'Earlier fills',
                  'Net / stress',
                  'Replay rule',
                  'Later fills',
                  'Later net / stress before rule',
                ].map((t) => (
                  <th className="px-2" key={t}>
                    {t}
                  </th>
                ))}
              </tr>
            </thead>
            <tbody>
              {s.rules.map((r) => (
                <tr key={r.regime + '/' + r.route} className="border-t border-slate-800">
                  <th className="py-2 text-left">
                    {r.regime} · {r.route}
                  </th>
                  <td>{r.fills}</td>
                  <td>{r.fills ? points(r.net) + ' / ' + points(r.stress) : '—'}</td>
                  <td className={r.pause ? 'text-amber-200' : ''}>
                    {r.pause ? 'Skip in replay' : 'Keep original'}
                  </td>
                  <td>{r.laterFills}</td>
                  <td>{r.laterFills ? points(r.laterNet) + ' / ' + points(r.laterStress) : '—'}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
      <div className="grid gap-2 md:grid-cols-2">
        {[s.recent, s.hourly].map((t, i) => (
          <div key={i} className="rounded-lg bg-slate-950 p-3 leading-6 tabular-nums">
            <b>
              {i ? 'Hourly sample' : 'All later slots'} · {t.pairs} pairs · {t.changed} changed
            </b>
            {t.pairs > 0 && (
              <>
                <p>Original → replay, points</p>
                <p>
                  Net {points(t.original)} → {points(t.filtered)} · Stress{' '}
                  {points(t.stressedOriginal)} → {points(t.stressedFiltered)}
                </p>
                <p>
                  Drawdown {points(t.originalDrawdown)} → {points(t.filteredDrawdown)} · Stress{' '}
                  {points(t.originalStressDrawdown)} → {points(t.filteredStressDrawdown)}
                </p>
              </>
            )}
          </div>
        ))}
      </div>
      <p>
        Private paper · {p.retained} of {p.matched} matching immediate signals retained. Mean R{' '}
        {points(p.originalR)} → {points(p.filteredR)} · Stress {points(p.originalStressR)} →{' '}
        {points(p.filteredStressR)}
      </p>
      <p>
        Skipped results count as zero. Delayed entries have no matching paper fill in this
        comparison. Rolling periods overlap. No live rule changes.
      </p>
    </details>
  )
}
