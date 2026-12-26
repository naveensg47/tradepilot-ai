/** Types of the test of the AI on past markets (ADR-0137), as the backend sends them. */

/** One version of the AI's instructions. */
export interface InstructionVersion {
  tag: string
  name: string
  summary: string
  /** True for the instructions the autopilot trades with. */
  live: boolean
}

/** What can be tested and what it would cost. */
export interface AiTestOptions {
  /** Why no test can be started, or null. */
  unavailable: string | null
  model: string
  /** First day tested, for example 2026-07-01; null when unknown. */
  cleanFrom: string | null
  symbols: string[]
  versions: InstructionVersion[]
  sizes: { moments: number; provablePct: number }[]
  dollarsPerRead: number
  /** A test ends rather than cost more than its estimate times this. */
  maxCostFactor: number
  /** What a test could use today without touching live trading. */
  freeTodayUsd: number
}

/** What to test. */
export interface AiTestRequest {
  symbols: string[]
  moments: number
  versions: string[]
  /** True to ask about past trades of the strategies (ADR-0142). */
  signals?: boolean
}

/** One test and where it stands. */
export interface AiTest {
  id: number
  status: 'PREPARING' | 'RUNNING' | 'DONE' | 'STOPPED' | 'FAILED'
  active: boolean
  request: AiTestRequest
  note: string | null
  estimatedUsd: number
  maxUsd: number
  spentUsd: number
  questions: number
  answered: number
  failed: number
  startedAt: string
  finishedAt: string | null
}

/** What a sample says about a difference. */
export type AiTestVerdict = 'BETTER' | 'WORSE' | 'NOT_PROVEN' | 'TOO_FEW'

/** One version's result over all tests. */
export interface VersionResult {
  tag: string
  name: string
  live: boolean
  answers: number
  forecasts: {
    count: number
    rightPct: number
    chancePct: number
    marginPct: number
    provablePct: number
    verdict: AiTestVerdict
  }
  trades: {
    reads: number
    trades: number
    wonPct: number
    chanceWonPct: number
    averageR: number
    edgeR: number
    marginR: number
    verdict: AiTestVerdict
  }
}

/** A version against the live one on the same past moments. */
export interface VersionComparison {
  tag: string
  name: string
  moments: number
  rightLeadPct: number
  marginPct: number
  verdict: AiTestVerdict
}

/** Whether the AI's veto on the strategies' trades helps (ADR-0142). */
export interface VetoResult {
  agreed: number
  rejected: number
  agreedR: number
  rejectedR: number
  allR: number
  leadR: number
  marginR: number
  verdict: AiTestVerdict
}

/** What all answers so far say. */
export interface AiScoreboard {
  veto: VetoResult
  versions: VersionResult[]
  comparisons: VersionComparison[]
}
