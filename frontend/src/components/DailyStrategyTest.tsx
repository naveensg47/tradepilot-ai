import { useMutation, useQueryClient } from '@tanstack/react-query'
import { checkStrategyHealthNow } from '../api/researchApi'
import type { StrategyHealth } from '../api/researchTypes'
import { assetName } from '../lib/decisions'
import { formatClock } from '../lib/discipline'
import { ADOPTED_KEY, HEALTH_KEY, LIVE_KEY, SEARCHES_KEY } from '../lib/strategyKeys'

/** What a daily test did, in one word. */
const ACTION_WORDS: Readonly<Record<StrategyHealth['action'], string>> = {
  REPLACED: 'Replaced',
  RETIRED: 'Stopped',
  SUGGESTED: 'Suggestion',
  NONE: '',
}

/** The daily test of the strategies in use: run it now, and what it changed or suggested. */
export function DailyStrategyTest({ actions }: { actions: StrategyHealth[] }) {
  const queryClient = useQueryClient()
  const checkNow = useMutation({
    mutationFn: checkStrategyHealthNow,
    onSuccess: () => {
      for (const queryKey of [HEALTH_KEY, ADOPTED_KEY, SEARCHES_KEY, LIVE_KEY]) {
        void queryClient.invalidateQueries({ queryKey })
      }
    },
  })
  return (
    <section aria-label="Daily test" className="space-y-2 text-xs text-slate-400">
      <p>
        Every morning at 07:00 your strategies are tested again on the last 90 days. One you picked
        yourself is never switched without you.{' '}
        <button
          type="button"
          disabled={checkNow.isPending}
          onClick={() => checkNow.mutate()}
          className="text-sky-300 hover:underline disabled:opacity-50"
        >
          {checkNow.isPending ? 'Testing…' : 'Test them now'}
        </button>
      </p>
      {checkNow.isError && (
        <p role="alert" className="text-rose-300">
          Could not test them now. Try again in a minute.
        </p>
      )}
      {actions.length > 0 && (
        <details>
          <summary className="cursor-pointer text-slate-300">
            What it changed or suggested ({actions.length})
          </summary>
          <ul className="mt-2 space-y-2">
            {actions.map((a) => (
              <li key={a.id}>
                <span className="font-medium text-slate-200">{ACTION_WORDS[a.action]}</span> ·{' '}
                {assetName(a.symbol)} · {formatClock(a.checkedAt)}. {a.report.description}.{' '}
                {a.report.reason} {a.report.outcome ?? ''}
              </li>
            ))}
          </ul>
        </details>
      )}
    </section>
  )
}
