import { useMutation, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { deleteCallFeedback, saveCallFeedback } from '../api/insightsApi'
import type { CallFeedback, CallVerdict } from '../api/insightsTypes'
import { CALL_FEEDBACK_KEY, useCallFeedback } from '../hooks/useCallFeedback'

/** Longest note the backend accepts. */
const NOTE_MAX = 500

/** Props of {@link CallFeedbackButtons}. */
interface CallFeedbackButtonsProps {
  decisionId: number
  /** Show the note box open (the decision panel) rather than behind "Add a note" (list rows). */
  withNote?: boolean
}

/**
 * Thumbs up or down on one AI call, with an optional short note (ADR-0046). Pressing the chosen
 * thumb again removes the rating. The AI reads your rating at its next market read and in the
 * nightly review, so it learns what you think good and bad calls are.
 */
export function CallFeedbackButtons({ decisionId, withNote = false }: CallFeedbackButtonsProps) {
  const queryClient = useQueryClient()
  const current = useCallFeedback().get(decisionId)
  const [noteOpen, setNoteOpen] = useState(withNote)
  const [draft, setDraft] = useState<string | null>(null)
  const note = draft ?? current?.note ?? ''

  /** Puts the server's answer into the shared list so every view updates at once. */
  const remember = (saved: CallFeedback | null) =>
    queryClient.setQueryData<CallFeedback[]>(CALL_FEEDBACK_KEY, (list = []) => [
      ...(saved ? [saved] : []),
      ...list.filter((f) => f.decisionId !== decisionId),
    ])
  const save = useMutation({
    mutationFn: (v: { verdict: CallVerdict; note: string }) =>
      saveCallFeedback(decisionId, v.verdict, v.note),
    onSuccess: (saved) => {
      remember(saved)
      setDraft(null)
    },
  })
  const remove = useMutation({
    mutationFn: () => deleteCallFeedback(decisionId),
    onSuccess: () => {
      remember(null)
      setDraft(null)
    },
  })
  const busy = save.isPending || remove.isPending

  /** Rates the call, or removes the rating when the same thumb is pressed again. */
  const press = (verdict: CallVerdict) => {
    if (current?.verdict === verdict) {
      remove.mutate()
    } else {
      save.mutate({ verdict, note })
    }
  }

  return (
    <div className="space-y-1.5 text-xs">
      <div className="flex flex-wrap items-center gap-1.5">
        <span className="text-slate-400">Your view:</span>
        <Thumb
          label="Good call"
          icon="👍"
          active={current?.verdict === 'GOOD'}
          tone="border-emerald-500/60 bg-emerald-500/15 text-emerald-200"
          disabled={busy}
          onClick={() => press('GOOD')}
        />
        <Thumb
          label="Bad call"
          icon="👎"
          active={current?.verdict === 'BAD'}
          tone="border-rose-500/60 bg-rose-500/15 text-rose-200"
          disabled={busy}
          onClick={() => press('BAD')}
        />
        {current && !noteOpen && (
          <button
            type="button"
            onClick={() => setNoteOpen(true)}
            className="text-sky-300 hover:underline"
          >
            {current.note ? 'Edit note' : 'Add a note'}
          </button>
        )}
        {current?.note && !noteOpen && (
          <span className="truncate text-slate-400 italic">“{current.note}”</span>
        )}
      </div>
      {noteOpen && (
        <div className="space-y-1">
          <textarea
            aria-label="Note for the AI"
            value={note}
            maxLength={NOTE_MAX}
            rows={2}
            placeholder="Optional: why was it good or bad? For example: entered too late, stop too tight."
            onChange={(e) => setDraft(e.target.value)}
            className="w-full rounded-md border border-slate-700 bg-slate-950 px-2 py-1 text-sm text-slate-100"
          />
          <div className="flex flex-wrap items-center gap-2">
            <button
              type="button"
              disabled={busy || !current || draft === null}
              onClick={() => current && save.mutate({ verdict: current.verdict, note })}
              className="rounded-md border border-slate-600 px-2 py-0.5 text-slate-200 hover:border-slate-400 disabled:opacity-40"
            >
              Save note
            </button>
            <span className="text-slate-500">
              {current
                ? 'Your note goes to the AI at its next read and into tomorrow’s review.'
                : 'Pick 👍 or 👎 first, then add a note.'}
            </span>
          </div>
        </div>
      )}
      {(save.error || remove.error) && (
        <p className="text-rose-300">Could not save your rating. Try again.</p>
      )}
    </div>
  )
}

/** One thumb button; pressed when it is your current rating. */
function Thumb({
  label,
  icon,
  active,
  tone,
  disabled,
  onClick,
}: {
  label: string
  icon: string
  active: boolean
  tone: string
  disabled: boolean
  onClick: () => void
}) {
  return (
    <button
      type="button"
      aria-label={label}
      aria-pressed={active}
      title={active ? `${label} (press again to remove)` : label}
      disabled={disabled}
      onClick={onClick}
      className={`rounded-md border px-2 py-0.5 ${
        active ? tone : 'border-slate-700 text-slate-300 hover:border-slate-500'
      } disabled:opacity-50`}
    >
      {icon}
    </button>
  )
}

/**
 * A small 👍 or 👎 next to a call in a list, when you have rated it.
 *
 * @param decisionId the call
 */
export function FeedbackMark({ decisionId }: { decisionId: number }) {
  const current = useCallFeedback().get(decisionId)
  if (!current) {
    return null
  }
  return (
    <span
      title={current.note ? `Your note: ${current.note}` : 'You rated this call'}
      aria-label={current.verdict === 'GOOD' ? 'You rated it good' : 'You rated it bad'}
    >
      {current.verdict === 'GOOD' ? '👍' : '👎'}
    </span>
  )
}
