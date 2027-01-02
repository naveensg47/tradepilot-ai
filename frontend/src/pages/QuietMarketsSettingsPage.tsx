import { WorkspaceTitle } from '../components/Workspace'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import type { ReactNode } from 'react'
import { ApiError } from '../api/http'
import {
  changeQuietMarkets,
  fetchQuietMarkets,
  fetchWeekendPause,
  setWeekendPause,
} from '../api/quietMarketsApi'
import type { QuietMarkets } from '../api/quietMarketsTypes'
import { SettingsTabs } from '../components/SettingsTabs'
import { assetName } from '../lib/decisions'
import { formatDayTime, HOLIDAY_CHOICES, holidayActionText, holidayLine } from '../lib/quietMarkets'

/** Query keys of this page. */
const QUIET_KEY = ['quiet-markets'] as const
const WEEKEND_KEY = ['weekend-pause'] as const

/** Error text from a failed call: the server's explanation when it gave one. */
function errorText(error: unknown): string {
  return error instanceof ApiError && error.detail ? error.detail : 'Could not save. Try again.'
}

/**
 * Settings › Quiet markets (/settings/quiet-markets): what the autopilot does on holidays
 * (ADR-0119) and around weekends (ADR-0048, ADR-0120), and whether a strong scalp may run on as a
 * swing (ADR-0121). Every change is saved at once.
 */
export function QuietMarketsSettingsPage() {
  const quiet = useQuery({
    queryKey: QUIET_KEY,
    queryFn: fetchQuietMarkets,
    refetchInterval: 60_000,
  })
  return (
    <div className="settings-layout">
      <WorkspaceTitle area="Settings" title="Quiet markets" />
      <SettingsTabs />
      {quiet.isPending && <p className="text-slate-400">Loading…</p>}
      {quiet.error && <p className="text-rose-300">Could not load these settings.</p>}
      {quiet.data && <QuietMarketsCards view={quiet.data} />}
    </div>
  )
}

/** The cards; they share one save, so a second click waits for the first. */
function QuietMarketsCards({ view }: { view: QuietMarkets }) {
  const queryClient = useQueryClient()
  const save = useMutation({
    mutationFn: changeQuietMarkets,
    onSuccess: (data) => {
      queryClient.setQueryData(QUIET_KEY, data)
      void queryClient.invalidateQueries({ queryKey: ['autopilot'] })
    },
  })
  return (
    <>
      {save.error && (
        <p role="alert" className="text-sm text-rose-300">
          {errorText(save.error)}
        </p>
      )}
      <HolidayCard
        view={view}
        saving={save.isPending}
        onChange={(holidayMode) => save.mutate({ holidayMode })}
      />
      <section aria-label="Weekends" className="space-y-3">
        <h2 className="text-lg font-semibold">Weekends</h2>
        <WeekendPauseSwitch />
        <Switch
          label="Get gold trades ready for the weekend gap"
          checked={view.weekendPrep}
          disabled={save.isPending}
          onChange={(weekendPrep) => save.mutate({ weekendPrep })}
        >
          Gold can reopen far from where it closed. In the last hour before the close, gold trades
          that are losing or flat are closed, and winners get a stop that keeps half of the profit.
          No new gold trades start in that hour. Bitcoin trades all weekend, so it is left alone.
        </Switch>
        <WeekendTimes view={view} />
      </section>
      <section aria-label="Scalp to swing" className="space-y-3">
        <h2 className="text-lg font-semibold">Big moves</h2>
        <Switch
          label="Let a strong scalp run on as a swing"
          checked={view.scalpToSwing}
          disabled={save.isPending}
          onChange={(scalpToSwing) => save.mutate({ scalpToSwing })}
        >
          When a scalp reaches target 2 and the 1 hour and 4 hour charts agree with it, the last
          part stays open for a bigger move. Its stop is already at break-even or better. While it
          runs, no new trade starts on that market.
        </Switch>
      </section>
    </>
  )
}

/** The holiday guard: what is on now, the choice, and the next holidays. */
function HolidayCard({
  view,
  saving,
  onChange,
}: {
  view: QuietMarkets
  saving: boolean
  onChange: (mode: QuietMarkets['holidayMode']) => void
}) {
  const now = holidayLine(view.holiday)
  return (
    <section aria-label="Holidays" className="space-y-3">
      <h2 className="text-lg font-semibold">Holidays</h2>
      <p className="text-sm text-slate-300">
        Few people trade on holidays, so prices jump more easily. Open trades keep their stop and
        targets and are still managed.
      </p>
      {now && <p className="rounded bg-amber-500/10 p-2 text-sm text-amber-200">{now}</p>}
      <fieldset disabled={saving} className="space-y-2">
        <legend className="sr-only">On holidays</legend>
        {HOLIDAY_CHOICES.map((choice) => (
          <label key={choice.mode} className="flex items-start gap-2 text-sm">
            <input
              type="radio"
              name="holiday-mode"
              checked={view.holidayMode === choice.mode}
              onChange={() => onChange(choice.mode)}
              className="mt-0.5 h-4 w-4 shrink-0"
            />
            <span>
              {choice.label}
              <span className="block text-xs text-slate-400">{choice.hint}</span>
            </span>
          </label>
        ))}
      </fieldset>
      {view.upcoming.length > 0 && (
        <>
          <h3 className="text-sm font-semibold">Coming up (your local time)</h3>
          <ul aria-label="Next holidays" className="space-y-1 text-sm text-slate-300">
            {view.upcoming.map((h) => (
              <li key={h.startsAt} className="flex flex-wrap justify-between gap-x-4">
                <span>
                  {h.name}
                  <span className="text-slate-400"> · {holidayActionText(h.action)}</span>
                </span>
                <span className="text-slate-400">
                  {formatDayTime(h.startsAt)} to {formatDayTime(h.endsAt)}
                </span>
              </li>
            ))}
          </ul>
        </>
      )}
    </section>
  )
}

/** The weekend pause (ADR-0048), which has its own endpoint. */
function WeekendPauseSwitch() {
  const queryClient = useQueryClient()
  const pause = useQuery({ queryKey: WEEKEND_KEY, queryFn: fetchWeekendPause })
  const save = useMutation({
    mutationFn: setWeekendPause,
    onSuccess: (data) => queryClient.setQueryData(WEEKEND_KEY, data),
  })
  if (pause.error) {
    return <p className="text-sm text-rose-300">Could not load the weekend pause.</p>
  }
  if (!pause.data) {
    return null
  }
  return (
    <>
      <Switch
        label="No new trades at the weekend"
        checked={pause.data.enabled}
        disabled={save.isPending}
        onChange={(enabled) => save.mutate(enabled)}
      >
        Applies to every market, {pause.data.window.replace('America/New_York', 'New York time')}.
        Open trades are still managed. Multi-day Bitcoin trades on the testnet may still start.
      </Switch>
      {save.error && (
        <p role="alert" className="text-sm text-rose-300">
          {errorText(save.error)}
        </p>
      )}
    </>
  )
}

/** When each closing market shuts and reopens next. */
function WeekendTimes({ view }: { view: QuietMarkets }) {
  if (view.weekends.length === 0) {
    return null
  }
  return (
    <ul aria-label="Next weekend" className="space-y-1 text-sm text-slate-300">
      {view.weekends.map((w) => (
        <li key={w.symbol}>
          {assetName(w.symbol)} closes {formatDayTime(w.closesAt)} and reopens{' '}
          {formatDayTime(w.reopensAt)} (your local time).
          {view.weekendPrep && ` Trades are made ready from ${formatDayTime(w.prepFrom)}.`}
        </li>
      ))}
    </ul>
  )
}

/** A checkbox with its explanation underneath. */
function Switch({
  label,
  checked,
  disabled,
  onChange,
  children,
}: {
  label: string
  checked: boolean
  disabled: boolean
  onChange: (on: boolean) => void
  children: ReactNode
}) {
  return (
    <div className="space-y-1">
      <label className="flex items-center gap-2 text-sm">
        <input
          type="checkbox"
          checked={checked}
          disabled={disabled}
          onChange={(e) => onChange(e.target.checked)}
          className="h-4 w-4"
        />
        {label}
      </label>
      <p className="pl-6 text-xs text-slate-400">{children}</p>
    </div>
  )
}
