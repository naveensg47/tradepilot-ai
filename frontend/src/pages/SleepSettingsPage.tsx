import { WorkspaceTitle } from '../components/Workspace'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { ApiError } from '../api/http'
import { fetchSleepMode, saveSleepSchedule, setAwayUntil } from '../api/sleepApi'
import type { SleepMode } from '../api/sleepTypes'
import { SettingsTabs } from '../components/SettingsTabs'
import { formatClock } from '../lib/discipline'
import { AWAY_PRESETS, hhmm, isOvernight, localInputToIso, presetUntil } from '../lib/sleep'

/** Query key of sleep mode. */
const SLEEP_KEY = ['sleep-mode'] as const

/** Error text from a failed call: the server's explanation when it gave one. */
function errorText(error: unknown): string {
  return error instanceof ApiError && error.detail ? error.detail : 'Could not save. Try again.'
}

/**
 * Settings › Sleep mode (/settings/sleep, ADR-0052): a nightly schedule or "I'm away until", and
 * what changes while asleep. Once a sleep starts it cannot be ended early, so starting one asks
 * for a confirmation first.
 */
export function SleepSettingsPage() {
  const sleep = useQuery({ queryKey: SLEEP_KEY, queryFn: fetchSleepMode, refetchInterval: 30_000 })
  return (
    <div className="settings-layout">
      <WorkspaceTitle area="Settings" title="Sleep mode" />
      <SettingsTabs />
      {sleep.isPending && <p className="text-slate-400">Loading…</p>}
      {sleep.error && <p className="text-rose-300">Could not load sleep mode.</p>}
      {sleep.data && (
        <>
          <NowCard view={sleep.data} />
          <ScheduleCard view={sleep.data} />
          <AwayCard view={sleep.data} />
        </>
      )}
    </div>
  )
}

/** Whether sleep mode is on now, until when, and what it changes. */
function NowCard({ view }: { view: SleepMode }) {
  return (
    <section
      aria-label="Sleep mode now"
      className={`space-y-3 rounded-lg border p-4 ${
        view.asleep ? 'border-indigo-500/50 bg-indigo-950/40' : 'border-slate-800 bg-slate-900'
      }`}
    >
      <h2 className="text-lg font-semibold">
        {view.asleep
          ? `😴 Asleep until ${formatClock(view.until)}`
          : 'Awake: your normal limits apply'}
      </h2>
      <p className="text-sm text-slate-300">
        {view.asleep
          ? 'The autopilot keeps trading, more carefully. This sleep cannot be ended early; you can only make it longer.'
          : view.nextStart
            ? `Next sleep starts at ${formatClock(view.nextStart)}.`
            : 'Sleep mode is off. Set a schedule or tell the app you are away.'}
      </p>
      <details className="text-sm text-slate-300">
        <summary className="cursor-pointer text-slate-200">What changes while asleep</summary>
        <ul className="mt-2 list-disc space-y-1 pl-5">
          {view.whileAsleep.map((line) => (
            <li key={line}>{line}</li>
          ))}
        </ul>
      </details>
    </section>
  )
}

/** The nightly schedule: on or off, start and end. */
function ScheduleCard({ view }: { view: SleepMode }) {
  const queryClient = useQueryClient()
  const [enabled, setEnabled] = useState(view.scheduleEnabled)
  const [start, setStart] = useState(hhmm(view.start))
  const [end, setEnd] = useState(hhmm(view.end))
  const save = useMutation({
    mutationFn: (schedule: Parameters<typeof saveSleepSchedule>[0]) => saveSleepSchedule(schedule),
    onSuccess: (data) => {
      queryClient.setQueryData(SLEEP_KEY, data)
      void queryClient.invalidateQueries({ queryKey: ['autopilot'] })
    },
  })
  const changed =
    enabled !== view.scheduleEnabled || start !== hhmm(view.start) || end !== hhmm(view.end)
  return (
    <section aria-label="Schedule" className="space-y-3">
      <h2 className="text-lg font-semibold">Every night</h2>
      <label className="flex items-center gap-2 text-sm">
        <input
          type="checkbox"
          checked={enabled}
          onChange={(e) => setEnabled(e.target.checked)}
          className="h-4 w-4"
        />
        Use sleep mode every day
      </label>
      <div className="flex flex-wrap items-end gap-3 text-sm">
        <label className="flex flex-col gap-1">
          <span className="text-slate-400">From</span>
          <input
            type="time"
            value={start}
            onChange={(e) => setStart(e.target.value)}
            className="rounded-md border border-slate-700 bg-slate-900 px-2 py-1"
          />
        </label>
        <label className="flex flex-col gap-1">
          <span className="text-slate-400">To</span>
          <input
            type="time"
            value={end}
            onChange={(e) => setEnd(e.target.value)}
            className="rounded-md border border-slate-700 bg-slate-900 px-2 py-1"
          />
        </label>
        <button
          type="button"
          disabled={!changed || save.isPending || start === end}
          onClick={() => save.mutate({ enabled, start, end })}
          className="rounded-md bg-sky-600 px-3 py-1.5 font-semibold text-white hover:bg-sky-500 disabled:opacity-50"
        >
          {save.isPending ? 'Saving…' : 'Save'}
        </button>
      </div>
      <p className="text-xs text-slate-400">
        Times are {view.zone === 'Asia/Kolkata' ? 'India time (IST)' : view.zone}
        {isOvernight(start, end) ? ', overnight' : ''}. Switching it off or making it shorter
        changes the next night, not one already running.
      </p>
      {start === end && (
        <p className="text-sm text-amber-200">Start and end must be different times.</p>
      )}
      {save.error && (
        <p role="alert" className="text-sm text-rose-300">
          {errorText(save.error)}
        </p>
      )}
    </section>
  )
}

/** "I'm away until": quick choices or a date and time, with a confirmation before it starts. */
function AwayCard({ view }: { view: SleepMode }) {
  const queryClient = useQueryClient()
  const [pending, setPending] = useState<string | null>(null)
  const [custom, setCustom] = useState('')
  const away = useMutation({
    mutationFn: (until: string | null) => setAwayUntil(until),
    onSuccess: (data) => {
      queryClient.setQueryData(SLEEP_KEY, data)
      void queryClient.invalidateQueries({ queryKey: ['autopilot'] })
      setPending(null)
    },
  })
  return (
    <section aria-label="Away" className="space-y-3">
      <h2 className="text-lg font-semibold">I&apos;m away</h2>
      <p className="text-sm text-slate-300">
        Starts sleep mode now, for example when you travel or go into a long meeting.
      </p>
      <div className="flex flex-wrap gap-2">
        {AWAY_PRESETS.map((p) => (
          <button
            key={p.label}
            type="button"
            onClick={() => setPending(presetUntil(p.hours))}
            className="rounded-md border border-slate-700 px-3 py-1.5 text-sm hover:border-slate-500"
          >
            Away for {p.label}
          </button>
        ))}
      </div>
      <div className="flex flex-wrap items-end gap-2 text-sm">
        <label className="flex flex-col gap-1">
          <span className="text-slate-400">Or until</span>
          <input
            type="datetime-local"
            value={custom}
            onChange={(e) => setCustom(e.target.value)}
            className="rounded-md border border-slate-700 bg-slate-900 px-2 py-1"
          />
        </label>
        <button
          type="button"
          disabled={!localInputToIso(custom)}
          onClick={() => setPending(localInputToIso(custom))}
          className="rounded-md border border-slate-700 px-3 py-1.5 hover:border-slate-500 disabled:opacity-50"
        >
          Set
        </button>
        {view.awayUntil && (
          <button
            type="button"
            onClick={() => away.mutate(null)}
            className="rounded-md px-3 py-1.5 text-slate-400 hover:text-slate-200"
          >
            Clear away time
          </button>
        )}
      </div>
      {pending && (
        <div
          role="alertdialog"
          aria-label="Start sleep mode"
          className="space-y-3 rounded-lg border border-indigo-500/50 bg-indigo-950/40 p-4 text-sm"
        >
          <p>
            Start sleep mode until <strong>{formatClock(pending)}</strong>? Once started it cannot
            be ended early.
          </p>
          <div className="flex gap-2">
            <button
              type="button"
              disabled={away.isPending}
              onClick={() => away.mutate(pending)}
              className="rounded-md bg-indigo-600 px-3 py-1.5 font-semibold text-white hover:bg-indigo-500 disabled:opacity-60"
            >
              {away.isPending ? 'Starting…' : 'Start sleep mode'}
            </button>
            <button
              type="button"
              onClick={() => setPending(null)}
              className="rounded-md border border-slate-700 px-3 py-1.5 hover:border-slate-500"
            >
              Cancel
            </button>
          </div>
        </div>
      )}
      {away.error && (
        <p role="alert" className="text-sm text-rose-300">
          {errorText(away.error)}
        </p>
      )}
    </section>
  )
}
