import { useMutation, useQueryClient } from '@tanstack/react-query'
import { useState, type FormEvent } from 'react'
import { saveTradeNote, type TradeNote } from '../api/journalApi'
import { ApiError } from '../api/http'
import { parseTags, SUGGESTED_TAGS, TRADE_NOTES_KEY } from '../lib/tradeNotes'

/**
 * The trader's journal note on one trade (ADR-0056). Saved notes are read by the nightly review,
 * so what is written here becomes a lesson for the AI.
 */
export function TradeNoteEditor({ tradeId, note }: { tradeId: number; note?: TradeNote }) {
  const queryClient = useQueryClient()
  const [text, setText] = useState(note?.note ?? '')
  const [tags, setTags] = useState((note?.tags ?? []).join(', '))
  const [saved, setSaved] = useState(false)
  const save = useMutation({
    mutationFn: (input: { text: string; tags: string[] }) =>
      saveTradeNote(tradeId, input.text, input.tags),
    onSuccess: () => {
      setSaved(true)
      void queryClient.invalidateQueries({ queryKey: TRADE_NOTES_KEY })
    },
  })

  /** Saves the note. */
  function onSubmit(event: FormEvent) {
    event.preventDefault()
    setSaved(false)
    save.mutate({ text, tags: parseTags(tags) })
  }

  /** Adds a suggested tag. */
  function addTag(tag: string) {
    const current = parseTags(tags)
    if (!current.includes(tag)) setTags([...current, tag].join(', '))
  }

  return (
    <form onSubmit={onSubmit} className="mt-2 space-y-2 rounded-lg bg-slate-950/60 p-3">
      <label className="block text-xs">
        <span className="text-slate-400">
          Your note: what did you see? The AI reads it in tomorrow's review.
        </span>
        <textarea
          value={text}
          maxLength={1000}
          rows={2}
          onChange={(e) => {
            setText(e.target.value)
            setSaved(false)
          }}
          placeholder="Stopped out by the CPI spike; entry was fine."
          className="mt-1 w-full rounded-md border border-slate-700 bg-slate-950 px-2 py-1 text-sm whitespace-normal"
        />
      </label>
      <div className="flex flex-wrap items-center gap-2 text-xs">
        <label className="flex items-center gap-2">
          <span className="text-slate-400">Tags</span>
          <input
            value={tags}
            onChange={(e) => {
              setTags(e.target.value)
              setSaved(false)
            }}
            placeholder="news, late-entry"
            className="w-48 rounded-md border border-slate-700 bg-slate-950 px-2 py-1"
          />
        </label>
        {SUGGESTED_TAGS.map((t) => (
          <button
            key={t}
            type="button"
            onClick={() => addTag(t)}
            className="rounded-full border border-slate-700 px-2 py-0.5 text-slate-300 hover:bg-slate-800"
          >
            + {t}
          </button>
        ))}
      </div>
      <div className="flex items-center gap-3 text-xs">
        <button
          type="submit"
          disabled={save.isPending}
          className="rounded-md bg-sky-600 px-3 py-1 font-medium text-white hover:bg-sky-500 disabled:opacity-60"
        >
          {save.isPending ? 'Saving…' : 'Save note'}
        </button>
        {saved && <span className="text-emerald-300">Saved</span>}
        {save.error && (
          <span className="text-rose-300">
            {save.error instanceof ApiError && save.error.detail
              ? save.error.detail
              : 'Could not save. Try again.'}
          </span>
        )}
      </div>
    </form>
  )
}
