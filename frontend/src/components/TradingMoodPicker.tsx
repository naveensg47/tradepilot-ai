import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { ApiError } from '../api/http'
import { fetchTradingMoods, MOOD_KEY, pickTradingMood } from '../api/moodApi'
import type { Mood, MoodKey, TradingMoods } from '../api/moodTypes'
import { currentMoodText, moodLines, riskText } from '../lib/moods'

/**
 * Calm, Balanced or Bold (ADR-0132): sets risk per trade, trades per day, the minimum signal score
 * and the safety modes together. Tapping a mood only shows what it would change; nothing is saved
 * until the trader confirms, and every limit can still be changed by hand below.
 */
export function TradingMoodPicker() {
  const moods = useQuery({ queryKey: MOOD_KEY, queryFn: fetchTradingMoods })
  return (
    <section aria-label="Trading mood" className="space-y-4">
      <div>
        <h2 className="text-lg font-semibold">Trading mood</h2>
        <p className="text-sm text-slate-300">
          Pick how careful the autopilot is. You see what changes before anything is saved.
        </p>
      </div>
      {moods.isPending && <p className="text-slate-400">Loading…</p>}
      {moods.isError && !moods.data && (
        <p className="text-sm text-rose-300">Could not load the trading moods.</p>
      )}
      {moods.data && <Picker data={moods.data} />}
    </section>
  )
}

/** The three moods, and the preview of the one tapped. */
function Picker({ data }: { data: TradingMoods }) {
  const queryClient = useQueryClient()
  const [looking, setLooking] = useState<MoodKey | null>(null)
  const pick = useMutation({
    mutationFn: pickTradingMood,
    onSuccess: (result) => {
      queryClient.setQueryData(MOOD_KEY, result)
      setLooking(null)
      void queryClient.invalidateQueries({ queryKey: ['discipline', 'settings'] })
      void queryClient.invalidateQueries({ queryKey: ['autopilot'] })
    },
  })
  const mood = data.moods.find((m) => m.key === looking && m.changes.length > 0)

  /** Shows a mood's changes, or hides them on a second tap. */
  const look = (key: MoodKey) => {
    pick.reset()
    setLooking(key === looking ? null : key)
  }

  return (
    <>
      <p className="text-sm text-slate-400">
        Now: <b className="font-semibold text-slate-100">{currentMoodText(data)}</b>. Risks up to{' '}
        {riskText(data.risk)}.
      </p>
      <div className="grid gap-3 sm:grid-cols-3">
        {data.moods.map((m) => (
          <MoodButton
            key={m.key}
            mood={m}
            current={m.key === data.current}
            open={m.key === mood?.key}
            disabled={pick.isPending}
            onLook={() => look(m.key)}
          />
        ))}
      </div>
      {mood && (
        <Preview
          mood={mood}
          data={data}
          saving={pick.isPending}
          onUse={() => pick.mutate(mood.key)}
          onCancel={() => look(mood.key)}
        />
      )}
      {pick.error && (
        <p role="alert" className="text-sm text-rose-300">
          {pick.error instanceof ApiError && pick.error.detail
            ? pick.error.detail
            : 'Could not save. Nothing was changed.'}
        </p>
      )}
      <p className="text-xs text-slate-500">
        Sleep mode, holidays, weekends and your other limits stay as you set them. After a loss, or
        while a safety mode is on, trades can be smaller than shown.
      </p>
    </>
  )
}

/** One mood: its name, one plain line, and what a trade risks in it. */
function MoodButton({
  mood,
  current,
  open,
  disabled,
  onLook,
}: {
  mood: Mood
  current: boolean
  open: boolean
  disabled: boolean
  onLook: () => void
}) {
  const border = open ? 'border-sky-500' : current ? 'border-emerald-500/60' : 'border-slate-700'
  return (
    <button
      type="button"
      aria-label={current ? `${mood.title}, picked` : `See what ${mood.title} changes`}
      aria-expanded={current ? undefined : open}
      disabled={disabled || current}
      onClick={onLook}
      className={`flex flex-col gap-1.5 rounded-xl border bg-slate-950 p-4 text-left ${border} enabled:hover:border-sky-500`}
    >
      <span className="flex items-center justify-between gap-2">
        <b className="font-semibold text-slate-100">{mood.title}</b>
        {current && <span className="text-xs font-medium text-emerald-300">Picked</span>}
      </span>
      <span className="text-sm text-slate-300">{mood.line}</span>
      <span className="mt-auto pt-1 text-xs text-slate-400">Risks up to {riskText(mood.risk)}</span>
    </button>
  )
}

/** What the tapped mood would change, with when, and the button that saves it. */
function Preview({
  mood,
  data,
  saving,
  onUse,
  onCancel,
}: {
  mood: Mood
  data: TradingMoods
  saving: boolean
  onUse: () => void
  onCancel: () => void
}) {
  const when = { NOW: 'Now', AT_RESET: 'From midnight', WITHDRAWS_WAITING: 'Stays as it is' }
  const lines = moodLines(mood, data.risk)
  return (
    <div
      role="region"
      aria-label={`What ${mood.title} changes`}
      className="space-y-3 rounded-xl border border-slate-700 p-4"
    >
      <h3 className="font-semibold text-slate-100">{mood.title} would change</h3>
      <ul className="divide-y divide-slate-800">
        {lines.map((l) => (
          <li
            key={l.key}
            className="grid grid-cols-[1fr_auto] gap-x-4 gap-y-0.5 py-2.5 text-sm sm:grid-cols-[1fr_auto_9rem]"
          >
            <span className="text-slate-300">{l.label}</span>
            <span className="text-right font-medium text-slate-100 tabular-nums">
              {l.from === l.to ? (
                `${l.to}, no change`
              ) : (
                <>
                  <span className="text-slate-400">{l.from}</span>
                  <span aria-hidden> → </span>
                  <span className="sr-only"> to </span>
                  {l.to}
                </>
              )}
            </span>
            <span
              className={`col-span-2 text-xs sm:col-span-1 sm:text-right ${
                l.effect === 'AT_RESET' ? 'text-amber-200' : 'text-emerald-300'
              }`}
            >
              {when[l.effect]}
            </span>
            {l.note && <span className="col-span-full text-xs text-slate-400">{l.note}</span>}
          </li>
        ))}
      </ul>
      {lines.some((l) => l.effect === 'AT_RESET') && (
        <p className="text-xs text-slate-400">
          Looser limits always wait until midnight, so a bad moment can never undo your plan.
        </p>
      )}
      <div className="flex flex-wrap gap-3">
        <button
          type="button"
          onClick={onUse}
          disabled={saving}
          className="rounded-md bg-sky-600 px-4 py-1.5 text-sm font-semibold text-white hover:bg-sky-500 disabled:opacity-50"
        >
          {saving ? 'Saving…' : `Use ${mood.title}`}
        </button>
        <button
          type="button"
          onClick={onCancel}
          disabled={saving}
          className="px-2 py-1.5 text-sm text-slate-300 hover:text-slate-100"
        >
          Keep my settings
        </button>
      </div>
    </div>
  )
}
