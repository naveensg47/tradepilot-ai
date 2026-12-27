import { useQuery } from '@tanstack/react-query'
import { useState } from 'react'
import { Link } from 'react-router'
import { errorText } from '../api/http'
import { fetchWithRules, WITH_RULES_KEY } from '../api/ownTradesApi'
import type { ReplayOutcome, RulesReplay } from '../api/ownTradesTypes'
import { formatSignedUsd, moneyTone } from '../lib/money'
import { usd } from '../lib/ownTrades'
import { replayLine, replayMeaning, replayNotes, ruleChanges } from '../lib/rulesReplay'

/**
 * A button that shows the same trades with the app's rules kept (ADR-0161).
 *
 * @param hasBalance whether Asset History is uploaded; sizes cannot be worked out without it
 */
export function RulesReplayCard({ hasBalance }: { hasBalance: boolean }) {
  const [open, setOpen] = useState(false)
  const replay = useQuery({
    queryKey: WITH_RULES_KEY,
    queryFn: fetchWithRules,
    enabled: open && hasBalance,
    // The settings may have changed since the last look.
    staleTime: 0,
    // A refusal says which file is missing; asking again does not help.
    retry: false,
  })
  return (
    <section aria-labelledby="with-rules-title" className="surface p-4 sm:p-5">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h2 id="with-rules-title" className="text-base font-semibold text-slate-100">
            What if you had followed the app's rules?
          </h2>
          <p className="mt-1 text-sm text-slate-400">
            {hasBalance ? (
              <>
                The same trades with the limits you have now in{' '}
                <Link to="/settings/discipline" className="text-sky-300 hover:underline">
                  Settings
                </Link>
                .
              </>
            ) : (
              'Add Asset History to see this. It holds your balance, which sets the size of a trade.'
            )}
          </p>
        </div>
        {hasBalance && (
          <button
            type="button"
            aria-expanded={open}
            onClick={() => setOpen(!open)}
            className="desk-link"
          >
            {open ? 'Hide' : 'Show with the rules'}
          </button>
        )}
      </div>
      {open && replay.isLoading && <p className="mt-4 text-sm text-slate-400">Working it out…</p>}
      {open && replay.error && (
        <p role="alert" className="mt-4 text-sm text-rose-300">
          {errorText(replay.error, 'Could not work this out. Try again in a moment.')}
        </p>
      )}
      {open && !replay.error && replay.data && <Comparison replay={replay.data} />}
    </section>
  )
}

/** Actual against "with the rules", then what each rule changed. */
function Comparison({ replay }: { replay: RulesReplay }) {
  const { actual, withRules } = replay
  const won = (o: ReplayOutcome) =>
    o.trades === 0 ? '–' : `${Math.round((100 * o.wins) / o.trades)}%`
  const rows: { label: string; value: (o: ReplayOutcome) => string }[] = [
    { label: 'Trades', value: (o) => String(o.trades) },
    { label: 'Won', value: won },
    { label: 'Fees', value: (o) => usd(o.fees) },
    { label: 'Largest loss', value: (o) => formatSignedUsd(o.worstTrade) },
  ]
  return (
    <div className="mt-4 border-t border-slate-800 pt-4">
      <p className="text-lg">
        <span className={`font-semibold ${moneyTone(withRules.net)}`}>
          {formatSignedUsd(withRules.net)}
        </span>{' '}
        <span className="text-slate-300">{replayLine(replay)}</span>
      </p>
      <p className="mt-1 text-sm text-amber-200">{replayMeaning(replay)}</p>

      <table className="mt-4 w-full max-w-lg text-sm tabular-nums">
        <thead className="text-xs text-slate-400">
          <tr>
            <td />
            <th className="py-1 text-right font-normal">What you did</th>
            <th className="py-1 text-right font-normal">With the rules</th>
          </tr>
        </thead>
        <tbody>
          <tr className="border-t border-slate-800">
            <th className="py-2 text-left font-normal">Result</th>
            <td className={`py-2 text-right ${moneyTone(actual.net)}`}>
              {formatSignedUsd(actual.net)}
            </td>
            <td className={`py-2 text-right ${moneyTone(withRules.net)}`}>
              {formatSignedUsd(withRules.net)}
            </td>
          </tr>
          {rows.map(({ label, value }) => (
            <tr key={label} className="border-t border-slate-800">
              <th className="py-2 text-left font-normal">{label}</th>
              <td className="py-2 text-right">{value(actual)}</td>
              <td className="py-2 text-right">{value(withRules)}</td>
            </tr>
          ))}
        </tbody>
      </table>

      <h3 className="mt-6 text-sm font-semibold text-slate-200">What each rule changed</h3>
      <p className="mt-1 text-xs text-slate-400">
        The rules are added one at a time, from top to bottom. In another order the amounts would
        differ.
      </p>
      <table className="mt-2 w-full text-sm tabular-nums">
        <thead className="text-xs text-slate-400">
          <tr>
            <th className="py-1 text-left font-normal">Rule</th>
            <th className="py-1 pl-3 text-right font-normal">Trades left</th>
            <th className="py-1 pl-3 text-right font-normal">Changed</th>
            <th className="hidden py-1 pl-3 text-right font-normal sm:table-cell">Result so far</th>
          </tr>
        </thead>
        <tbody>
          {ruleChanges(replay).map((line) => (
            <tr key={line.rule} className="border-t border-slate-800 align-top">
              <th className="py-2 text-left font-normal">{line.text}</th>
              <td className="py-2 pl-3 text-right">{line.trades}</td>
              <td className={`py-2 pl-3 text-right ${moneyTone(line.change)}`}>
                {Math.abs(line.change) < 0.005 ? 'Nothing' : formatSignedUsd(line.change)}
              </td>
              <td className="hidden py-2 pl-3 text-right sm:table-cell">
                {formatSignedUsd(line.net)}
              </td>
            </tr>
          ))}
        </tbody>
      </table>

      <details className="mt-4 text-sm text-slate-400">
        <summary className="cursor-pointer text-slate-300">What this can and cannot show</summary>
        <ul className="mt-2 list-disc space-y-1.5 pl-5">
          {replayNotes(replay).map((note) => (
            <li key={note}>{note}</li>
          ))}
        </ul>
      </details>
    </div>
  )
}
