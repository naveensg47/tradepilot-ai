import { formatWhen } from '../lib/format'
import { WorkspaceTitle } from '../components/Workspace'
import { Link } from 'react-router'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useState, type FormEvent } from 'react'
import {
  addCalendarEvent,
  deleteCalendarEvent,
  fetchCalendarEvents,
  fetchDisciplineSettings,
  updateDisciplineSettings,
} from '../api/autopilotApi'
import type {
  CalendarEvent,
  DisciplineSettingRow,
  DisciplineSettingsResponse,
} from '../api/autopilotTypes'
import { ApiError } from '../api/http'
import { fetchTradingMoods, MOOD_KEY } from '../api/moodApi'
import { SettingsTabs } from '../components/SettingsTabs'
import { TradingMoodPicker } from '../components/TradingMoodPicker'
import { useNow } from '../hooks/useNow'
import { CALENDAR_ATTRIBUTION, eventSourceLabel } from '../lib/news'
import {
  configuredValue,
  configuredValues,
  formatClock,
  editedValues,
  looseLimits,
  looseLimitsTitle,
  looseness,
  rowChange,
  settingsVersion,
} from '../lib/discipline'

const SETTINGS_KEY = ['discipline', 'settings'] as const

/** Limits picked from a list instead of typed as a number (ADR-0072). */
const CHOICES: Readonly<Record<string, { value: string; label: string }[]>> = {
  goodDayStop: [
    { value: '0', label: 'Trade at half size' },
    { value: '1', label: 'Stop for the day' },
  ],
}

/** Plain names for limits whose server label is written for the API (ADR-0072). */
const LABELS: Readonly<Record<string, string>> = {
  goodDayPct: 'Protect a good day once up (% of balance)',
  goodDayStop: 'After a good day',
  drawdownBrakePct: 'Recovery mode after a fall from the best balance (%)',
}

/** Help lines that say more than the allowed range. */
const HINTS: Readonly<Record<string, string>> = {
  goodDayPct: '0 turns it off. Counts profit already banked today.',
  goodDayStop: 'Half size keeps trading but risks less; stop waits for midnight.',
  drawdownBrakePct: '0 turns it off. Trades risk half until half of the fall is won back.',
}
const EVENTS_KEY = ['discipline', 'events'] as const

/**
 * A limit's value as the trader reads it: the choice's words for a pick-list limit, else the number.
 *
 * @param key the limit
 * @param value its value as the server sent it
 */
function shown(key: string, value: string): string {
  const choice = CHOICES[key]?.find((c) => c.value === String(Number(value)))
  return choice ? `“${choice.label}”` : value
}

/**
 * Settings › Discipline (/settings/discipline, Phase 2b): the trading moods (ADR-0132), the limits
 * that protect the account, and the big-news calendar. The rule is stated where the user acts: stricter limits apply now, looser
 * ones wait until midnight, so nobody can loosen a rule in the heat of the moment (ADR-0014).
 */
export function DisciplineSettingsPage() {
  return (
    <div className="settings-layout">
      <WorkspaceTitle area="Settings" title="Discipline" />
      <SettingsTabs />
      <TradingMoodPicker />
      <LimitsForm />
      <NewsCalendar />
    </div>
  )
}

/**
 * The small line under a limit's name: its standard value, the range and any extra help.
 *
 * @param row the limit as the server sent it
 */
function helpText(row: DisciplineSettingRow): string {
  if (CHOICES[row.key]) {
    return HINTS[row.key] ?? ''
  }
  const range = `${row.min} to ${row.max}`
  const values = row.standard ? `Standard ${row.standard} · you can set ${range}` : range
  return HINTS[row.key] ? `${values}. ${HINTS[row.key]}` : values
}

/** Error text from a failed call: the server's explanation when it gave one. */
function errorText(error: unknown, fallback: string): string {
  return error instanceof ApiError && error.detail ? error.detail : fallback
}

/** The limits form. */
function LimitsForm() {
  const settings = useQuery({ queryKey: SETTINGS_KEY, queryFn: fetchDisciplineSettings })
  if (settings.isPending) {
    return <p className="text-slate-400">Loading…</p>
  }
  if (settings.error) {
    return <p className="text-rose-300">Could not load your limits.</p>
  }
  return <LimitsFormBody data={settings.data} />
}

/**
 * The loaded form; inputs start at the values the user has asked for. When the server's values
 * change while it is open (another screen, or a waiting change took effect at midnight), an
 * untouched form quietly takes the new values, but typed edits are never thrown away: the form
 * keeps them, checks them against the new values and says what changed (U10: no silent reset).
 */
function LimitsFormBody({ data }: { data: DisciplineSettingsResponse }) {
  const queryClient = useQueryClient()
  const now = useNow(60_000)
  const version = settingsVersion(data.settings)
  const [start, setStart] = useState(() => ({ version, values: configuredValues(data.settings) }))
  const [inputs, setInputs] = useState<Record<string, string>>(start.values)
  const [changedElsewhere, setChangedElsewhere] = useState(false)
  const [message, setMessage] = useState<string | null>(null)
  if (start.version !== version) {
    // The server's values moved under the form. Adjusting state while rendering is React's way
    // to follow a prop change without an extra render pass.
    const fresh = configuredValues(data.settings)
    const edits = editedValues(inputs, start.values)
    setStart({ version, values: fresh })
    if (Object.keys(edits).length > 0) {
      setChangedElsewhere(true)
      setInputs({ ...fresh, ...edits })
    } else {
      setChangedElsewhere(false)
      setInputs(fresh)
    }
  }

  /** Throws away the typed edits and starts again from the server's values. */
  const startAgain = () => {
    setInputs(start.values)
    setChangedElsewhere(false)
  }

  const save = useMutation({
    mutationFn: updateDisciplineSettings,
    onSuccess: (result) => {
      // Our own save is not a change "elsewhere": restart the form from what the server now holds
      // before the cache update re-renders it.
      const saved = configuredValues(result.settings)
      setStart({ version: settingsVersion(result.settings), values: saved })
      setInputs(saved)
      setChangedElsewhere(false)
      queryClient.setQueryData(SETTINGS_KEY, result)
      void queryClient.invalidateQueries({ queryKey: MOOD_KEY })
      void queryClient.invalidateQueries({ queryKey: ['autopilot'] })
      const waiting = result.settings.filter((r) => r.pendingValue != null).length
      setMessage(
        [
          result.tightened.length > 0 ? 'Stricter limits are in force now.' : null,
          waiting > 0 ? `Looser limits start at ${formatClock(result.nextReset, now)}.` : null,
        ]
          .filter(Boolean)
          .join(' ') || 'Saved.',
      )
    },
  })

  // The server never risks more than its own cap, whatever the limit says (ADR-0127, ADR-0132).
  const risk = useQuery({ queryKey: MOOD_KEY, queryFn: fetchTradingMoods }).data?.risk
  const riskCap = risk && Number(risk.limit) > Number(risk.bestSetup) ? risk.bestSetup : null

  const effects = data.settings.map((r) => ({
    row: r,
    effect: rowChange(r, inputs[r.key] ?? configuredValue(r)),
  }))
  const invalid = effects.some((e) => e.effect === 'invalid')
  const changed = effects.filter((e) => e.effect !== 'none' && e.effect !== 'invalid')

  /** Sends only the rows the user changed; a waiting change on another row is left alone. */
  const submit = (event: FormEvent) => {
    event.preventDefault()
    setMessage(null)
    save.mutate(Object.fromEntries(changed.map((e) => [e.row.key, Number(inputs[e.row.key])])))
  }

  return (
    <form onSubmit={submit} className="space-y-4">
      <p className="text-sm text-slate-300">
        Making a limit <b>stricter</b> works right away. Making it <b>looser</b> waits until
        midnight, so a bad moment can never undo your plan.
      </p>
      {changedElsewhere && (
        <div role="alert" className="rounded-lg bg-amber-500/10 p-3 text-sm text-amber-200">
          Your limits changed while this page was open (on another screen, or a waiting change
          started at midnight). Your unsaved edits are kept and checked against the new values
          below.{' '}
          <button type="button" onClick={startAgain} className="underline hover:text-amber-100">
            Start again from the new values
          </button>
        </div>
      )}
      {(changed.length > 0 || invalid) && (
        <div className="surface edit-summary" role="status">
          Unsaved · {changed.filter((e) => e.effect === 'now').length} immediate ·{' '}
          {changed.filter((e) => e.effect === 'at-reset').length} at reset ·{' '}
          {changed.filter((e) => e.effect === 'withdraw').length} withdrawals{' '}
          {invalid && '· Fix invalid values before saving'}
        </div>
      )}
      <LooseLimitsNote rows={data.settings} />
      <div className="divide-y divide-slate-800 rounded-xl border border-slate-800">
        {effects.map(({ row, effect }) => (
          <div key={row.key} className="flex flex-wrap items-center gap-3 p-3">
            <label htmlFor={row.key} className="min-w-56 flex-1 text-sm text-slate-200">
              {LABELS[row.key] ?? row.label}
              <span className="block text-xs text-slate-500">{helpText(row)}</span>
              {row.key === 'riskPct' && riskCap && (
                <span className="block text-xs text-amber-200">
                  Above {riskCap} changes little: no trade risks more than {riskCap}% today.
                </span>
              )}
            </label>
            {CHOICES[row.key] ? (
              <select
                id={row.key}
                value={String(Number(inputs[row.key] ?? configuredValue(row)))}
                onChange={(e) => setInputs({ ...inputs, [row.key]: e.target.value })}
                className="w-40 rounded-md border border-slate-700 bg-slate-950 px-2 py-1 text-sm"
              >
                {CHOICES[row.key].map((c) => (
                  <option key={c.value} value={c.value}>
                    {c.label}
                  </option>
                ))}
              </select>
            ) : (
              <input
                id={row.key}
                inputMode="decimal"
                value={inputs[row.key] ?? configuredValue(row)}
                onChange={(e) => setInputs({ ...inputs, [row.key]: e.target.value })}
                className="w-24 rounded-md border border-slate-700 bg-slate-950 px-2 py-1 text-right text-sm"
              />
            )}
            <span className="flex w-56 flex-col gap-1.5 text-xs max-sm:empty:hidden">
              <LooseMark row={row} value={inputs[row.key] ?? configuredValue(row)} />
              {effect === 'now' && (
                <span className="text-emerald-300">
                  Stricter than {shown(row.key, row.value)}: applies now
                </span>
              )}
              {effect === 'at-reset' && (
                <span className="text-amber-200">
                  Looser than {shown(row.key, row.value)}: applies at midnight
                </span>
              )}
              {effect === 'invalid' && <span className="text-rose-300">Not allowed</span>}
              {effect === 'none' && row.pendingValue != null && (
                <span className="text-slate-400">
                  Waiting for {formatClock(row.pendingAppliesAt, now)}; {row.value} until then. Set
                  it back to {row.value} to withdraw.
                </span>
              )}
              {effect === 'withdraw' && (
                <span className="text-amber-200">Withdraws the waiting change</span>
              )}
            </span>
          </div>
        ))}
      </div>
      <div className="flex items-center gap-3">
        <button
          type="submit"
          disabled={invalid || changed.length === 0 || save.isPending}
          className="rounded-md bg-sky-600 px-4 py-1.5 text-sm font-semibold text-white hover:bg-sky-500 disabled:opacity-50"
        >
          Save
        </button>
        {message && <p className="text-sm text-slate-300">{message}</p>}
        {save.error && (
          <p role="alert" className="text-sm text-rose-300">
            {errorText(save.error, 'Could not save.')}
          </p>
        )}
      </div>
    </form>
  )
}

/**
 * Says once that some limits in force are much looser than the app's standard (ADR-0163). It is a
 * reminder, not a barrier: nothing is blocked and nothing has to be confirmed.
 */
function LooseLimitsNote({ rows }: { rows: readonly DisciplineSettingRow[] }) {
  const loose = looseLimits(rows)
  if (loose.length === 0) {
    return null
  }
  const dailyLoss = loose.find((r) => r.key === 'dailyLossPct')
  return (
    <div
      role="status"
      aria-label="Loose limits"
      className="rounded-lg border border-amber-500/40 bg-amber-500/10 px-4 py-3 text-sm text-amber-100"
    >
      <p className="font-semibold">{looseLimitsTitle(loose.length)}</p>
      <p className="mt-0.5 text-xs text-amber-200/90">
        {dailyLoss && `The day stops only after losing ${dailyLoss.value}% of the balance. `}
        That is your choice, and nothing is blocked; this only keeps it in sight.
      </p>
    </div>
  )
}

/** The mark next to one limit: how much looser than the standard the typed value is. */
function LooseMark({ row, value }: { row: DisciplineSettingRow; value: string }) {
  const loose = looseness(row, value)
  return (
    loose && (
      <span
        className={`w-fit rounded-full px-2.5 py-1 font-medium ${
          loose === 'much' ? 'bg-amber-500/15 text-amber-200' : 'bg-slate-800 text-slate-300'
        }`}
      >
        {loose === 'much' ? 'Much looser than standard' : 'A little looser'}
      </span>
    )
  )
}

/** The manual big-news calendar. */
function NewsCalendar() {
  const queryClient = useQueryClient()
  const events = useQuery({ queryKey: EVENTS_KEY, queryFn: () => fetchCalendarEvents(30) })
  const [title, setTitle] = useState('')
  const [when, setWhen] = useState('')
  const [impact, setImpact] = useState<CalendarEvent['impact']>('HIGH')
  const refresh = () => {
    void queryClient.invalidateQueries({ queryKey: EVENTS_KEY })
    void queryClient.invalidateQueries({ queryKey: ['autopilot'] })
  }
  const add = useMutation({
    mutationFn: addCalendarEvent,
    onSuccess: () => {
      setTitle('')
      setWhen('')
      refresh()
    },
  })
  const remove = useMutation({ mutationFn: deleteCalendarEvent, onSuccess: refresh })

  /** Adds the typed event; the browser's local time is converted to an ISO instant. */
  const submit = (event: FormEvent) => {
    event.preventDefault()
    add.mutate({ title, eventTime: new Date(when).toISOString(), impact })
  }

  return (
    <section aria-label="Big news calendar" className="space-y-3">
      <h2 className="text-lg font-semibold">Big news calendar</h2>
      <p className="text-sm text-slate-300">
        Big scheduled news (rate decisions, inflation, jobs reports). For high-impact news the
        autopilot opens no new trades from shortly before to shortly after it. US news is added by
        itself; you can add anything else here.{' '}
        <Link to="/autopilot/news" className="text-sky-300 hover:underline">
          How far each kind moved prices before
        </Link>
      </p>
      <form onSubmit={submit} className="flex flex-wrap items-end gap-2">
        <label className="text-xs text-slate-400">
          What
          <input
            value={title}
            onChange={(e) => setTitle(e.target.value)}
            placeholder="US inflation (CPI)"
            maxLength={120}
            className="block w-56 rounded-md border border-slate-700 bg-slate-950 px-2 py-1 text-sm text-slate-100"
          />
        </label>
        <label className="text-xs text-slate-400">
          When
          <input
            type="datetime-local"
            value={when}
            onChange={(e) => setWhen(e.target.value)}
            className="block rounded-md border border-slate-700 bg-slate-950 px-2 py-1 text-sm text-slate-100"
          />
        </label>
        <label className="text-xs text-slate-400">
          Impact
          <select
            value={impact}
            onChange={(e) => setImpact(e.target.value as CalendarEvent['impact'])}
            className="block rounded-md border border-slate-700 bg-slate-950 px-2 py-1 text-sm text-slate-100"
          >
            <option value="HIGH">High (pause trading)</option>
            <option value="MEDIUM">Medium (note only)</option>
            <option value="LOW">Low (note only)</option>
          </select>
        </label>
        <button
          type="submit"
          disabled={!title.trim() || !when || add.isPending}
          className="rounded-md bg-sky-600 px-3 py-1.5 text-sm font-semibold text-white hover:bg-sky-500 disabled:opacity-50"
        >
          Add
        </button>
      </form>
      {(add.error || remove.error) && (
        <p role="alert" className="text-sm text-rose-300">
          {errorText(add.error ?? remove.error, 'That did not work. Try again.')}
        </p>
      )}
      {events.isSuccess && events.data.length === 0 && (
        <p className="text-sm text-slate-400">No news events in the next 30 days.</p>
      )}
      <ul className="space-y-1">
        {events.data?.map((e) => (
          <li
            key={e.id}
            className="flex items-center gap-3 rounded-md border border-slate-800 px-3 py-2 text-sm"
          >
            <span className="w-40 text-slate-400">{formatWhen(e.eventTime)}</span>
            <span className="flex-1 text-slate-200">{e.title}</span>
            <span className="text-xs text-slate-500">{eventSourceLabel(e.source)}</span>
            <span className={`text-xs ${e.impact === 'HIGH' ? 'text-rose-300' : 'text-slate-400'}`}>
              {e.impact === 'HIGH' ? 'High' : e.impact === 'MEDIUM' ? 'Medium' : 'Low'}
            </span>
            {/* Automatic news would come back with the next read of the calendar. */}
            {e.source === 'MANUAL' && (
              <button
                type="button"
                onClick={() => remove.mutate(e.id)}
                className="text-xs text-slate-400 hover:text-rose-300"
              >
                Remove
              </button>
            )}
          </li>
        ))}
      </ul>
      {events.data?.some((e) => e.source === 'FEED') && (
        <p className="text-xs text-slate-500">
          <a
            href={CALENDAR_ATTRIBUTION.url}
            target="_blank"
            rel="noopener noreferrer"
            className="hover:underline"
          >
            {CALENDAR_ATTRIBUTION.text}
          </a>
        </p>
      )}
    </section>
  )
}
