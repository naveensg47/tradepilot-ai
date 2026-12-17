import { getAuthJson, requestJson } from './http'
import type { LearningProposal, ProposalDecision, ProposalDraft } from './learningTypes'

/** Base path of the learning proposals API (R17, ADR-0088). */
const PROPOSALS_API = '/api/v1/learning-proposals'

/** The newest version of each of the trader's proposals, newest first. */
export function fetchProposals(): Promise<LearningProposal[]> {
  return getAuthJson<LearningProposal[]>(PROPOSALS_API)
}

/**
 * Writes a new proposal. It is only recorded: no setting, strategy or prompt changes.
 *
 * @param draft the words and the replay evidence
 */
export function propose(draft: ProposalDraft): Promise<LearningProposal> {
  return requestJson<LearningProposal>(PROPOSALS_API, { method: 'POST', body: draft, auth: true })
}

/**
 * Records the trader's decision on a waiting proposal. Accepting applies nothing by itself.
 *
 * @param key the proposal
 * @param decision accepted, rejected or withdrawn
 */
export function decide(key: string, decision: ProposalDecision): Promise<LearningProposal> {
  return requestJson<LearningProposal>(`${PROPOSALS_API}/${encodeURIComponent(key)}/decision`, {
    method: 'POST',
    body: { decision },
    auth: true,
  })
}
