import { useState } from 'react'

/** Props of {@link AdoptReview}. */
interface AdoptReviewProps {
  /** Button text before the review, for example "Adopt" or "Adopt playbook". */
  label: string
  /** Why adopting is not possible (shown on the disabled button), or null when it is. */
  blockedReason: string | null
  /** Already in use: the button says "Adopted" and does nothing. */
  inUse: boolean
  /** The plain facts to review (see adoptionFacts). */
  facts: readonly string[]
  /** What will be used and where, for example "Copper Falcon for scalps on Gold". */
  target: string
  pending: boolean
  error: string | null
  onConfirm: () => void
  /** What using it means; the Delta account's practice days when left out. */
  note?: string
}

/** What adopting means on the Delta account (ADR-0148). */
const DELTA_NOTE =
  'Past results do not promise future ones. A strategy that is new here practises for a few days ' +
  'before it places orders; you can start it sooner or stop it at any time. If another one is in ' +
  'use here, that one stops now.'

/**
 * Adopting a strategy in two steps (R18, U07 "explicit promotion review"; no promotion from a
 * report alone): the first press opens a short review of the facts that matter (months, sample
 * size, worst dip, costs, checks), and only "Adopt now" changes what the autopilot trades.
 */
export function AdoptReview({
  label,
  blockedReason,
  inUse,
  facts,
  target,
  pending,
  error,
  onConfirm,
  note = DELTA_NOTE,
}: AdoptReviewProps) {
  const [open, setOpen] = useState(false)
  if (!open || inUse) {
    return (
      <div className="flex shrink-0 flex-col items-end gap-1">
        <button
          type="button"
          disabled={blockedReason != null || inUse}
          onClick={() => setOpen(true)}
          title={blockedReason ?? `Review before using ${target}`}
          className="rounded-md bg-emerald-600 px-3 py-1.5 text-sm font-semibold text-white hover:bg-emerald-500 disabled:opacity-40"
        >
          {inUse ? 'Adopted' : `Review and ${label.toLowerCase()}`}
        </button>
      </div>
    )
  }
  return (
    <section
      aria-label="Review before adopting"
      className="w-full max-w-sm rounded-lg border border-emerald-600/40 bg-emerald-600/5 p-3 text-sm"
    >
      <p className="font-medium text-slate-100">Use {target}?</p>
      <ul className="mt-2 list-disc space-y-1 pl-5 text-slate-300">
        {facts.map((f) => (
          <li key={f}>{f}</li>
        ))}
      </ul>
      <p className="mt-2 text-xs text-slate-400">{note}</p>
      <div className="mt-3 flex gap-2">
        <button
          type="button"
          disabled={pending}
          onClick={onConfirm}
          className="rounded-md bg-emerald-600 px-3 py-1.5 font-semibold text-white hover:bg-emerald-500 disabled:opacity-40"
        >
          {pending ? 'Adopting…' : 'Adopt now'}
        </button>
        <button type="button" className="desk-link" onClick={() => setOpen(false)}>
          Cancel
        </button>
      </div>
      {error && (
        <p role="alert" className="mt-2 text-xs text-rose-300">
          {error}
        </p>
      )}
    </section>
  )
}
