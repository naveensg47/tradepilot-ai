import { useMutation, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { ApiError } from '../../api/http'
import { startPastDayAi, stopPastDayAi } from '../../api/pastDayApi'
import type { PastDayAi } from '../../api/pastDayTypes'
import { usd } from '../../lib/aiTest'
import { aiKey } from '../../lib/pastDay'

/** How often the AI is asked, in plain words. */
function every(minutes: number): string {
  return minutes === 60
    ? 'Every hour'
    : minutes > 60
      ? `Every ${minutes / 60} hours`
      : `Every ${minutes} minutes`
}

/** The server's explanation when it gave one. */
function errorText(error: unknown): string {
  return error instanceof ApiError && error.detail ? error.detail : 'That did not work. Try again.'
}

/**
 * Lets the AI trade the day (ADR-0200). It costs money inside the daily AI limit, so the price is on
 * the button and nothing is asked before the tap.
 */
export function AiPart({
  market,
  day,
  ai,
  doneHint = 'Press Play to watch its trades.',
}: {
  market: string
  day: string
  ai: PastDayAi
  /** What to do once the AI has traded. */
  doneHint?: string
}) {
  const client = useQueryClient()
  const [picked, setPicked] = useState<number | null>(null)
  const done = { onSuccess: (data: PastDayAi) => client.setQueryData(aiKey(market, day), data) }
  const start = useMutation({
    mutationFn: (minutes: number) => startPastDayAi(market, day, minutes),
    ...done,
  })
  const stop = useMutation({ mutationFn: () => stopPastDayAi(market, day), ...done })
  const { run } = ai
  const working = run?.status === 'WAITING' || run?.status === 'ASKED'
  // A way that was already paid for is not offered again.
  const choices = ai.choices.filter(
    (c) => !(run?.status === 'DONE' && run.everyMinutes === c.everyMinutes),
  )
  const choice = choices.find((c) => c.everyMinutes === picked) ?? choices[0]
  const error = start.error ?? stop.error

  return (
    <section aria-label="Let the AI trade this day" className="space-y-3 surface p-4">
      <h2 className="card-title">
        {run?.status === 'DONE' ? 'The AI traded this day' : 'Let the AI trade this day'}
      </h2>
      {run?.status === 'DONE' && (
        <p className="text-sm text-slate-300">
          {run.questions} looks at the market, {every(run.everyMinutes).toLowerCase()}, for{' '}
          {usd(run.costUsd ?? run.expectedUsd)}. {doneHint}
        </p>
      )}
      {working && run && (
        <div className="space-y-2">
          <p className="text-sm text-slate-300">
            {run.status === 'ASKED'
              ? 'The AI is working through the day. This usually takes minutes, at most a day. You can leave this page.'
              : (run.note ?? 'Getting ready to ask the AI.')}
          </p>
          <button
            type="button"
            disabled={stop.isPending}
            onClick={() => stop.mutate()}
            className="rounded-md border border-slate-600 px-3 py-1.5 text-sm text-slate-200 hover:border-slate-400 disabled:opacity-50"
          >
            {stop.isPending ? 'Stopping…' : 'Stop'}
          </button>
        </div>
      )}
      {(run?.status === 'FAILED' || run?.status === 'STOPPED') && run.note && (
        <p className="text-sm text-amber-200">{run.note}</p>
      )}
      {!working && choice && (
        <>
          <p className="text-sm text-slate-300">
            {run?.status === 'DONE'
              ? 'You can also let it look more or less often.'
              : 'At each look the AI sees only what was known then, and decides to buy, sell or stay out.'}
          </p>
          <div
            role="group"
            aria-label="How often the AI looks"
            className="segments w-fit flex-wrap"
          >
            {choices.map((c) => (
              <button
                key={c.everyMinutes}
                type="button"
                aria-pressed={c === choice}
                onClick={() => setPicked(c.everyMinutes)}
              >
                {every(c.everyMinutes)}
              </button>
            ))}
          </div>
          <div className="flex flex-wrap items-center gap-x-4 gap-y-2">
            <button
              type="button"
              disabled={start.isPending}
              onClick={() => start.mutate(choice.everyMinutes)}
              className="rounded-md bg-sky-600 px-4 py-2 text-sm font-semibold text-white hover:bg-sky-500 disabled:opacity-50"
            >
              {start.isPending ? 'Starting…' : `Start for about ${usd(choice.expectedUsd)}`}
            </button>
            <p className="max-w-md text-xs text-slate-400">
              {choice.questions} looks, never more than {usd(choice.mostUsd)}, inside your daily AI
              limit.{' '}
              {choice.mostUsd > ai.freeTodayUsd
                ? `Only ${usd(ai.freeTodayUsd)} is free beside live trading today, so it waits until there is room.`
                : `${usd(ai.freeTodayUsd)} is free beside live trading today.`}
            </p>
          </div>
        </>
      )}
      {ai.unavailable && !working && run?.status !== 'DONE' && (
        <p role="note" className="text-sm text-amber-200">
          {ai.unavailable}
        </p>
      )}
      {error && (
        <p role="alert" className="text-sm text-rose-300">
          {errorText(error)}
        </p>
      )}
    </section>
  )
}
