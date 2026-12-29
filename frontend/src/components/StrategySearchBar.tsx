import { useMutation } from '@tanstack/react-query'
import { useState } from 'react'
import { errorText } from '../api/http'
import { startSearch } from '../api/researchApi'
import type { StrategySearch, TradingStyle } from '../api/researchTypes'
import { STYLE_LABELS } from '../lib/research'

/** Props of {@link StrategySearchBar}. */
interface StrategySearchBarProps {
  style: TradingStyle
  symbols: string[]
  /** The newest search, of any trade type; only one can run at a time. */
  latest: StrategySearch | undefined
  /** Progress of the running search, or null when none runs. */
  progress: string | null
  onStarted: () => void
}

/** Looks for new strategies of one trade type on every market, in the background. */
export function StrategySearchBar({
  style,
  symbols,
  latest,
  progress,
  onStarted,
}: StrategySearchBarProps) {
  const [years, setYears] = useState(2)
  const start = useMutation({
    mutationFn: () => startSearch({ symbols, years, styles: [style] }),
    onSuccess: onStarted,
  })
  const word = STYLE_LABELS[style].toLowerCase()
  return (
    <section aria-label="Find new strategies" className="surface space-y-2 p-4">
      <div className="flex flex-wrap items-center gap-3">
        <button
          type="button"
          disabled={progress != null || start.isPending}
          onClick={() => start.mutate()}
          className="rounded-md bg-sky-600 px-4 py-2 text-sm font-semibold text-white hover:bg-sky-500 disabled:opacity-50"
        >
          {progress != null ? 'Searching…' : `Find new ${word} strategies`}
        </button>
        <label className="text-sm text-slate-300">
          in the last{' '}
          <select
            value={years}
            onChange={(e) => setYears(Number(e.target.value))}
            className="rounded-md border border-slate-700 bg-slate-900 px-2 py-1"
          >
            <option value={1}>1 year</option>
            <option value={2}>2 years</option>
          </select>{' '}
          of prices
        </label>
      </div>
      {progress != null ? (
        <p role="status" className="text-sm text-sky-200">
          {progress}
        </p>
      ) : (
        <p className="text-xs text-slate-400">
          Tries thousands of combinations, picks the best on the older months, then checks them on
          the newest months. Takes a few minutes, uses no AI and costs nothing.
        </p>
      )}
      {latest?.status === 'FAILED' && (
        <p role="alert" className="text-sm text-rose-300">
          The last search stopped: {latest.error ?? 'unknown error'}
        </p>
      )}
      {start.error && (
        <p role="alert" className="text-sm text-rose-300">
          {errorText(start.error, 'The search could not start.')}
        </p>
      )}
    </section>
  )
}
