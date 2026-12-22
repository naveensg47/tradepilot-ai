import { useState } from 'react'
import type { DateFilterState } from '../hooks/useDateFilter'
import {
  DATE_PRESET_LABELS,
  filterDays,
  isDay,
  type DateFilter,
  type DatePreset,
} from '../lib/dateFilter'

/** Every ready-made choice, in button order. */
const ALL_PRESETS: readonly DatePreset[] = ['any', 'today', 'yesterday', '7d', '30d']

/**
 * The date filter above a list (ADR-0117): Latest, Today, Yesterday, 7 days, 30 days, or "Pick
 * dates" for any day or span of days.
 *
 * @param label what is filtered, for screen readers, for example "Trade dates"
 * @param state the filter, from useDateFilter
 * @param presets the ready-made choices to offer; all of them by default
 */
export function DateFilterBar({
  label,
  state,
  presets = ALL_PRESETS,
}: {
  label: string
  state: DateFilterState
  presets?: readonly DatePreset[]
}) {
  const { filter, setFilter, today } = state
  const custom = filter.preset === 'custom'
  const pickDates = () => {
    // Start from the days on screen, so the picker opens where the trader already is.
    const days = filterDays(filter, today) ?? { from: today, to: today }
    setFilter({ preset: 'custom', ...days })
  }
  return (
    <div role="group" aria-label={label} className="flex flex-wrap items-center gap-2 text-sm">
      <div className="flex flex-wrap gap-1 rounded-lg bg-slate-950/60 p-1 ring-1 ring-slate-800">
        {presets.map((preset) => (
          <Choice
            key={preset}
            text={DATE_PRESET_LABELS[preset]}
            chosen={filter.preset === preset}
            onChoose={() => setFilter({ preset })}
          />
        ))}
        <Choice text="Pick dates" chosen={custom} onChoose={pickDates} />
      </div>
      {custom && <DayInputs from={filter.from} to={filter.to} today={today} onChange={setFilter} />}
    </div>
  )
}

/** One button of the filter. */
function Choice({
  text,
  chosen,
  onChoose,
}: {
  text: string
  chosen: boolean
  onChoose: () => void
}) {
  return (
    <button
      type="button"
      aria-pressed={chosen}
      onClick={onChoose}
      className={`rounded-md px-3 py-1 ${chosen ? 'bg-sky-500/20 text-sky-100 shadow-sm' : 'text-slate-400 hover:text-slate-200'}`}
    >
      {text}
    </button>
  )
}

/**
 * The two day fields. What is being typed stays here until both days are real and in order, so a
 * half-typed date never reloads the list.
 */
function DayInputs({
  from,
  to,
  today,
  onChange,
}: {
  from: string
  to: string
  today: string
  onChange: (next: DateFilter) => void
}) {
  const [draft, setDraft] = useState({ from, to })
  const edit = (next: { from: string; to: string }) => {
    setDraft(next)
    if (isDay(next.from) && isDay(next.to) && next.from <= next.to) {
      onChange({ preset: 'custom', ...next })
    }
  }
  const field = (key: 'from' | 'to', text: string) => (
    <label className="flex items-center gap-1.5 text-slate-400">
      {text}
      <input
        type="date"
        max={today}
        value={draft[key]}
        onChange={(e) => edit({ ...draft, [key]: e.target.value })}
        className="rounded-md border border-slate-700 bg-slate-950 px-2 py-1 text-slate-100"
      />
    </label>
  )
  return (
    <div className="flex flex-wrap items-center gap-2">
      {field('from', 'From')}
      {field('to', 'To')}
      {draft.from && draft.to && draft.from > draft.to && (
        <span role="alert" className="text-xs text-amber-300">
          The first day must not be after the last day.
        </span>
      )}
    </div>
  )
}
