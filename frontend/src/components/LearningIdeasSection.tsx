import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { type ReactNode, useState } from 'react'
import type { DayReplay } from '../api/dayReplayTypes'
import { decide, fetchProposals, propose } from '../api/learningApi'
import type { LearningProposal, ProposalDecision } from '../api/learningTypes'
import { clockText } from '../lib/dayReplay'
import { instrumentName } from '../lib/instruments'
import {
  asOfInstant,
  draftProblem,
  evidenceLine,
  MAX_TITLE,
  plansKnownAt,
  PROPOSAL_STATUS,
} from '../lib/replayLearning'

/** Query key of the trader's proposals. */
const PROPOSALS_KEY = ['learning-proposals']

/** An empty form. */
const EMPTY = { title: '', change: '', reason: '' }

/**
 * Improvement ideas (R17, U09): while replaying a day the trader writes down what they would
 * change, with the replay moment and the plans drawn by then attached as evidence. Ideas are only
 * recorded; accepting one changes nothing in the autopilot by itself.
 */
export function LearningIdeasSection({ day, clock }: { day: DayReplay; clock: number }) {
  const queryClient = useQueryClient()
  const proposals = useQuery({
    queryKey: PROPOSALS_KEY,
    queryFn: fetchProposals,
    staleTime: 60_000,
  })
  const [open, setOpen] = useState(false)
  const [form, setForm] = useState(EMPTY)
  const [tried, setTried] = useState(false)
  const problem = draftProblem(form)
  const at = Math.floor(clock / 60) * 60
  const cited = plansKnownAt(day, at)

  const save = useMutation({
    mutationFn: () =>
      propose({
        title: form.title.trim(),
        change: form.change.trim(),
        reason: form.reason.trim(),
        symbol: day.symbol,
        day: day.date,
        asOf: asOfInstant(clock),
        planIds: cited,
      }),
    onSuccess: () => {
      setForm(EMPTY)
      setTried(false)
      setOpen(false)
      void queryClient.invalidateQueries({ queryKey: PROPOSALS_KEY })
    },
  })

  return (
    <section
      aria-label="Improvement ideas"
      className="rounded-lg border border-slate-800 bg-slate-900 p-3"
    >
      <div className="flex flex-wrap items-center justify-between gap-2">
        <h2 className="text-sm font-semibold text-slate-200">Your improvement ideas</h2>
        {!open && (
          <button
            type="button"
            onClick={() => setOpen(true)}
            className="rounded-md border border-slate-700 px-3 py-1 text-xs text-slate-200 hover:bg-slate-800"
          >
            Write an idea from {clockText(at, day.zone)}
          </button>
        )}
      </div>
      <p className="mt-1 text-xs text-slate-400">
        Ideas are only kept as a record. Accepting one does not change the autopilot: you make the
        change yourself in Settings.
      </p>
      {open && (
        <form
          className="mt-2 space-y-2"
          onSubmit={(e) => {
            e.preventDefault()
            setTried(true)
            if (problem == null) save.mutate()
          }}
        >
          <Field label="Name">
            <input
              value={form.title}
              maxLength={MAX_TITLE}
              onChange={(e) => setForm({ ...form, title: e.target.value })}
              className="block w-full rounded-md border border-slate-700 bg-slate-950 px-2 py-1 text-sm text-white"
            />
          </Field>
          <Field label="What would you change?">
            <textarea
              rows={2}
              value={form.change}
              onChange={(e) => setForm({ ...form, change: e.target.value })}
              className="block w-full rounded-md border border-slate-700 bg-slate-950 px-2 py-1 text-sm text-white"
            />
          </Field>
          <Field label="Why, from what you saw?">
            <textarea
              rows={2}
              value={form.reason}
              onChange={(e) => setForm({ ...form, reason: e.target.value })}
              className="block w-full rounded-md border border-slate-700 bg-slate-950 px-2 py-1 text-sm text-white"
            />
          </Field>
          <p className="text-xs text-slate-400">
            Attached: {instrumentName(day.symbol) ?? day.symbol} · {day.date} at{' '}
            {clockText(at, day.zone)} · {cited.length === 1 ? '1 plan' : `${cited.length} plans`}{' '}
            drawn by then
          </p>
          {tried && problem && <p className="text-xs text-amber-300">{problem}</p>}
          {save.isError && (
            <p className="text-xs text-rose-300">
              {save.error instanceof Error ? save.error.message : 'Could not save the idea.'}
            </p>
          )}
          <div className="flex gap-2">
            <button
              type="submit"
              disabled={save.isPending}
              className="rounded-md bg-sky-600 px-3 py-1 text-xs font-medium text-white hover:bg-sky-500 disabled:opacity-50"
            >
              {save.isPending ? 'Saving…' : 'Save idea'}
            </button>
            <button
              type="button"
              onClick={() => {
                setOpen(false)
                setTried(false)
              }}
              className="rounded-md border border-slate-700 px-3 py-1 text-xs text-slate-300 hover:bg-slate-800"
            >
              Cancel
            </button>
          </div>
        </form>
      )}
      {proposals.isError && (
        <p className="mt-2 text-xs text-rose-300">Could not load your ideas.</p>
      )}
      {proposals.data && proposals.data.length > 0 && (
        <ul className="mt-2 divide-y divide-slate-800 text-sm">
          {proposals.data.map((p) => (
            <ProposalRow key={p.key} proposal={p} />
          ))}
        </ul>
      )}
    </section>
  )
}

/** A labelled form field. */
function Field({ label, children }: { label: string; children: ReactNode }) {
  return (
    <label className="block text-xs text-slate-400">
      {label}
      <span className="mt-1 block">{children}</span>
    </label>
  )
}

/** One idea with its status and, while it waits, the decision buttons. */
export function ProposalRow({ proposal }: { proposal: LearningProposal }) {
  const queryClient = useQueryClient()
  const decision = useMutation({
    mutationFn: (d: ProposalDecision) => decide(proposal.key, d),
    onSuccess: () => void queryClient.invalidateQueries({ queryKey: PROPOSALS_KEY }),
  })
  const waiting = proposal.status === 'PROPOSED'
  return (
    <li className="py-2">
      <div className="flex flex-wrap items-baseline gap-x-2">
        <span className="font-medium text-slate-100">{proposal.title}</span>
        {proposal.version > 1 && (
          <span className="text-xs text-slate-500">version {proposal.version}</span>
        )}
        <span className={`ml-auto text-xs ${waiting ? 'text-amber-300' : 'text-slate-400'}`}>
          {PROPOSAL_STATUS[proposal.status]}
        </span>
      </div>
      <p className="text-xs text-slate-300">Change: {proposal.change}</p>
      <p className="text-xs text-slate-400">Why: {proposal.reason}</p>
      <p className="text-xs text-slate-500">
        {evidenceLine(proposal, (s) => instrumentName(s) ?? s)}
      </p>
      {waiting && (
        <div className="mt-1 flex gap-2">
          {(
            [
              ['ACCEPTED', 'Accept'],
              ['REJECTED', 'Reject'],
              ['WITHDRAWN', 'Withdraw'],
            ] as const
          ).map(([d, label]) => (
            <button
              key={d}
              type="button"
              disabled={decision.isPending}
              onClick={() => decision.mutate(d)}
              className="rounded-md border border-slate-700 px-2 py-0.5 text-xs text-slate-200 hover:bg-slate-800 disabled:opacity-50"
            >
              {label}
            </button>
          ))}
        </div>
      )}
      {decision.isError && (
        <p className="text-xs text-rose-300">
          {decision.error instanceof Error ? decision.error.message : 'Could not record that.'}
        </p>
      )}
    </li>
  )
}
