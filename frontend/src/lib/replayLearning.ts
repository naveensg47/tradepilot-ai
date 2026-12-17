/**
 * Plain-language helpers for the learning side of Replay a day (R17, U09): the "as of" snapshot,
 * the actual vs "if left to run" comparison and the trader's improvement ideas. Pure, so tested.
 */
import type { DayReplay, PlanComparison } from '../api/dayReplayTypes'
import type { LearningProposal, ProposalDraft, ProposalStatus } from '../api/learningTypes'
import { WHAT_IF_LABELS } from './dayReplay'
import { formatR } from './whatIf'

/** Plain words for each proposal status. */
export const PROPOSAL_STATUS: Record<ProposalStatus, string> = {
  PROPOSED: 'Waiting for your decision',
  ACCEPTED: 'Accepted (you make the change)',
  REJECTED: 'Rejected',
  WITHDRAWN: 'Withdrawn',
  SUPERSEDED: 'Replaced by a newer version',
}

/** Longest title the server accepts. */
export const MAX_TITLE = 120

/** Longest change or reason the server accepts. */
export const MAX_TEXT = 2000

/**
 * The replay clock as a whole-minute ISO instant, so moving the slider within a minute reuses the
 * same "as of" answer.
 *
 * @param clock replay clock in epoch seconds
 */
export function asOfInstant(clock: number): string {
  return new Date(Math.floor(clock / 60) * 60 * 1000).toISOString()
}

/**
 * Ids of the plans the AI had drawn by the moment: the evidence a new idea cites.
 *
 * @param day the loaded day
 * @param clock replay clock in epoch seconds
 */
export function plansKnownAt(day: DayReplay, clock: number): number[] {
  return day.plans.filter((v) => Date.parse(v.plan.createdAt) / 1000 <= clock).map((v) => v.plan.id)
}

/** What the trader did with a plan, in plain words. */
export function actualLine(row: PlanComparison): string {
  if (row.tradeId == null) {
    return row.planStatus === 'FIRED' ? 'Fired, no trade recorded' : 'Not traded'
  }
  if (row.actualR == null) {
    return row.tradeStatus === 'OPEN' ? 'Trade still open' : 'Trade not finished or not filled'
  }
  return `Traded: ${formatR(row.actualR)}`
}

/** What the plan would have done if left to run, in plain words. */
export function hypotheticalLine(row: PlanComparison): string {
  if (row.hypothetical == null) return 'Unknown'
  const label = WHAT_IF_LABELS[row.hypothetical] ?? row.hypothetical.toLowerCase()
  return row.hypotheticalR == null ? label : `${label} (${formatR(row.hypotheticalR)})`
}

/**
 * How much better or worse the real trade did than leaving the plan to run, in R, or null when
 * either side is unknown. Positive means the real trade did better.
 */
export function gapR(row: PlanComparison): number | null {
  if (row.actualR == null || row.hypotheticalR == null) return null
  return Math.round((row.actualR - row.hypotheticalR) * 100) / 100
}

/**
 * Why a draft cannot be saved yet, or null when it can.
 *
 * @param draft the words the trader typed
 */
export function draftProblem(
  draft: Pick<ProposalDraft, 'title' | 'change' | 'reason'>,
): string | null {
  if (!draft.title.trim()) return 'Give the idea a short name.'
  if (draft.title.trim().length > MAX_TITLE) return `Keep the name under ${MAX_TITLE} characters.`
  if (!draft.change.trim()) return 'Say what you would change.'
  if (!draft.reason.trim()) return 'Say why, from what you saw.'
  if (draft.change.length > MAX_TEXT || draft.reason.length > MAX_TEXT) {
    return `Keep each box under ${MAX_TEXT} characters.`
  }
  return null
}

/**
 * Where a proposal came from, for example "Gold · 2026-12-14 at 10:15 · 2 plans".
 *
 * @param proposal the proposal
 * @param name instrument display name lookup
 * @param zone IANA zone for the time
 */
export function evidenceLine(
  proposal: LearningProposal,
  name: (symbol: string) => string,
  zone = 'Asia/Kolkata',
): string {
  const e = proposal.evidence
  const parts: string[] = []
  if (e.symbol) parts.push(name(e.symbol))
  if (e.day) {
    const time = e.asOf
      ? new Intl.DateTimeFormat('en-GB', {
          hour: '2-digit',
          minute: '2-digit',
          timeZone: zone,
        }).format(new Date(e.asOf))
      : null
    parts.push(time ? `${e.day} at ${time}` : e.day)
  }
  if (e.planIds.length > 0)
    parts.push(e.planIds.length === 1 ? '1 plan' : `${e.planIds.length} plans`)
  return parts.length > 0 ? parts.join(' · ') : 'No replay attached'
}
