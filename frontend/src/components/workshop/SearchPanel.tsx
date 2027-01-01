import { errorText } from '../../api/http'
import { startStrategySearch } from '../../api/workshopApi'
import type { AccountStrategies } from '../../api/workshopTypes'
import { useWorkshopChange } from '../../hooks/useWorkshop'
import { formatWhen } from '../../lib/format'

/** What the newest search found, said plainly, and the button to search again. */
export function SearchPanel({ account, data }: { account: string; data: AccountStrategies }) {
  const start = useWorkshopChange(account, () => startStrategySearch(account))
  const running = data.search?.status === 'RUNNING'
  const report = data.found?.report
  const passed = report?.findings.filter((f) => f.verdict === 'HELD_UP').length ?? 0
  return (
    <section aria-label="Search" className="surface flex flex-wrap items-center gap-4 p-4">
      <div className="min-w-0 flex-1 basis-72 space-y-1 text-sm">
        {report && data.found ? (
          <>
            <p className="font-medium text-slate-100">
              {passed === 0
                ? 'No strategy passed every check.'
                : `${passed} ${passed === 1 ? 'strategy' : 'strategies'} passed every check.`}
            </p>
            <p className="text-slate-400">
              {report.tried.toLocaleString('en-US')} tried on past prices,{' '}
              {formatWhen(data.found.at)}.
              {passed === 0 &&
                ' The best ones below could be luck. Let them prove themselves in the league before you rely on them.'}
            </p>
          </>
        ) : (
          <p className="text-slate-300">No search has finished yet.</p>
        )}
        {running && (
          <p role="status" className="text-sky-200">
            {data.search?.progress}
          </p>
        )}
        {data.search?.status === 'FAILED' && (
          <p role="alert" className="text-rose-300">
            The last search stopped: {data.search.progress}
          </p>
        )}
        {start.error && (
          <p role="alert" className="text-rose-300">
            {errorText(start.error, 'The search could not start.')}
          </p>
        )}
      </div>
      <div className="space-y-1 sm:text-right">
        <button
          type="button"
          disabled={running || start.isPending}
          onClick={() => start.mutate(undefined)}
          className="rounded-md bg-sky-600 px-4 py-2 text-sm font-semibold text-white hover:bg-sky-500 disabled:opacity-50"
        >
          {running ? 'Searching…' : 'Find strategies'}
        </button>
        <p className="text-xs text-slate-400">About a minute, free. Also runs every Saturday.</p>
      </div>
    </section>
  )
}
