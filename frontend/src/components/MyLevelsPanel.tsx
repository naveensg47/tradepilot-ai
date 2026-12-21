import { useMutation, useQueryClient } from '@tanstack/react-query'
import { useState, type FormEvent } from 'react'
import { ApiError } from '../api/http'
import { addLevel, moveLevel, removeLevel, type UserLevel } from '../api/levelsApi'
import { useMyLevels } from '../hooks/useMyLevels'
import { formatAge } from '../lib/format'

/** Most levels on one chart; the server refuses more (ADR-0111). */
const MAX_LEVELS = 10

/** Props of {@link MyLevelsPanel}. */
interface Props {
  symbol: string
  /** Whether the next click on the chart adds a level. */
  picking: boolean
  onPickingChange: (picking: boolean) => void
}

/**
 * "Your levels" under the chart (ADR-0111): add a level by clicking the chart or typing a price,
 * change its price or label, or remove it. Telegram pings you when price reaches one, and the AI
 * reads each as "Your level at X".
 */
export function MyLevelsPanel({ symbol, picking, onPickingChange }: Props) {
  const levels = useMyLevels(symbol)
  const client = useQueryClient()
  const refresh = () => client.invalidateQueries({ queryKey: ['levels', symbol] })
  const [price, setPrice] = useState('')
  const [note, setNote] = useState('')
  const add = useMutation({
    mutationFn: () => addLevel(symbol, price.trim(), note.trim() || null),
    onSuccess: () => {
      setPrice('')
      setNote('')
      return refresh()
    },
  })
  const move = useMutation({
    mutationFn: (v: { id: number; price: string; note: string | null }) =>
      moveLevel(v.id, v.price, v.note),
    onSuccess: refresh,
  })
  const remove = useMutation({ mutationFn: removeLevel, onSuccess: refresh })

  if (levels.error instanceof ApiError && levels.error.status === 403) {
    return (
      <p className="px-3 pb-3 text-xs text-slate-500">
        Your own chart levels are available on the account that trades.
      </p>
    )
  }
  const list = levels.data ?? []
  const full = list.length >= MAX_LEVELS
  const failure = [add.error, move.error, remove.error].find(Boolean)
  const submit = (e: FormEvent) => {
    e.preventDefault()
    if (price.trim()) add.mutate()
  }
  return (
    <section aria-label="Your levels" className="space-y-2 border-t border-slate-800 px-3 py-3">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <h3 className="text-sm font-semibold">Your levels</h3>
        <button
          type="button"
          disabled={full}
          aria-pressed={picking}
          className="rounded border border-amber-500/50 px-2 py-1 text-xs text-amber-200 disabled:opacity-40 aria-pressed:bg-amber-500/20"
          onClick={() => onPickingChange(!picking)}
        >
          {picking ? 'Cancel' : 'Add level on chart'}
        </button>
      </div>
      <p className="text-xs text-slate-400">
        {picking
          ? 'Click the chart at the price you want.'
          : 'Telegram pings you when price reaches one, and the AI reads them as your levels.'}
      </p>
      <form onSubmit={submit} className="flex flex-wrap items-center gap-2 text-sm">
        <input
          aria-label="Level price"
          inputMode="decimal"
          placeholder="Price"
          value={price}
          onChange={(e) => setPrice(e.target.value)}
          className="w-28 rounded border border-slate-700 bg-slate-900 px-2 py-1 font-mono"
        />
        <input
          aria-label="Level label"
          placeholder="Label (optional)"
          maxLength={60}
          value={note}
          onChange={(e) => setNote(e.target.value)}
          className="min-w-0 flex-1 rounded border border-slate-700 bg-slate-900 px-2 py-1"
        />
        <button
          type="submit"
          disabled={!price.trim() || full || add.isPending}
          className="rounded bg-amber-500/20 px-3 py-1 text-amber-100 disabled:opacity-40"
        >
          Add
        </button>
      </form>
      {failure && (
        <p role="alert" className="text-xs text-rose-300">
          {failure instanceof ApiError && failure.detail ? failure.detail : 'Could not save.'}
        </p>
      )}
      {list.length === 0 ? (
        <p className="text-xs text-slate-500">No levels yet.</p>
      ) : (
        <ul className="divide-y divide-slate-800/80 text-sm">
          {list.map((l) => (
            <LevelRow
              key={`${l.id}:${l.price}:${l.note ?? ''}`}
              level={l}
              onSave={(p, n) => move.mutate({ id: l.id, price: p, note: n })}
              onRemove={() => remove.mutate(l.id)}
            />
          ))}
        </ul>
      )}
    </section>
  )
}

/** One level: its price and label, editable in place, when it was last reached, and remove. */
function LevelRow({
  level,
  onSave,
  onRemove,
}: {
  level: UserLevel
  onSave: (price: string, note: string | null) => void
  onRemove: () => void
}) {
  const [price, setPrice] = useState(level.price)
  const [note, setNote] = useState(level.note ?? '')
  const changed = price.trim() !== level.price || note.trim() !== (level.note ?? '')
  const save = () => {
    if (changed && price.trim()) onSave(price.trim(), note.trim() || null)
  }
  return (
    <li className="flex flex-wrap items-center gap-2 py-1.5">
      <input
        aria-label={`Price of level ${level.price}`}
        inputMode="decimal"
        value={price}
        onChange={(e) => setPrice(e.target.value)}
        onBlur={save}
        onKeyDown={(e) => e.key === 'Enter' && save()}
        className="w-28 rounded border border-transparent bg-transparent px-1 font-mono text-amber-200 hover:border-slate-700 focus:border-slate-600"
      />
      <input
        aria-label={`Label of level ${level.price}`}
        placeholder="No label"
        maxLength={60}
        value={note}
        onChange={(e) => setNote(e.target.value)}
        onBlur={save}
        onKeyDown={(e) => e.key === 'Enter' && save()}
        className="min-w-0 flex-1 rounded border border-transparent bg-transparent px-1 text-slate-300 hover:border-slate-700 focus:border-slate-600"
      />
      <span className="text-xs text-slate-500">
        {level.lastReachedAt ? `reached ${formatAge(level.lastReachedAt)}` : 'not reached yet'}
      </span>
      <button
        type="button"
        aria-label={`Remove level ${level.price}`}
        className="rounded px-2 text-slate-400 hover:bg-slate-800 hover:text-rose-300"
        onClick={onRemove}
      >
        ×
      </button>
    </li>
  )
}
