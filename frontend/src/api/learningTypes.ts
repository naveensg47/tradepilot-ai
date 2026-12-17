/**
 * Shapes of /api/v1/learning-proposals (R17, ADR-0088). They mirror LearningProposal in
 * backend/modules/journal/learning. A proposal is an idea the trader writes while replaying a day;
 * nothing applies it automatically.
 */

/** PROPOSED waits for a decision; SUPERSEDED means a newer version replaced it. */
export type ProposalStatus = 'PROPOSED' | 'ACCEPTED' | 'REJECTED' | 'WITHDRAWN' | 'SUPERSEDED'

/** The decisions a trader can record. */
export type ProposalDecision = 'ACCEPTED' | 'REJECTED' | 'WITHDRAWN'

/** Where the idea came from: the replayed market, day, moment and plans. */
export interface ProposalEvidence {
  symbol: string | null
  /** yyyy-MM-dd. */
  day: string | null
  /** ISO instant of the replay moment. */
  asOf: string | null
  planIds: number[]
}

/** One version of a proposal. */
export interface LearningProposal {
  id: number
  key: string
  version: number
  title: string
  change: string
  reason: string
  evidence: ProposalEvidence
  status: ProposalStatus
  createdAt: string
  decidedAt: string | null
}

/** A new proposal or a new version, as the trader writes it. */
export interface ProposalDraft {
  title: string
  change: string
  reason: string
  symbol: string | null
  day: string | null
  asOf: string | null
  planIds: number[]
}
