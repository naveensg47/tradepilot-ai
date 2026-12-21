import type { Problem } from '../lib/problems'

/**
 * Shows a {@link Problem}: rose for a key or token to fix, amber for an outage or a set-up gap,
 * always with a title in words so colour is never the only signal.
 */
export function ProblemNote({ problem }: { problem: Problem }) {
  const fix = problem.kind === 'CREDENTIAL'
  return (
    <div role="alert" className={`text-sm ${fix ? 'text-rose-300' : 'text-amber-200'}`}>
      <p className="font-medium">{problem.title}</p>
      <p>{problem.text}</p>
    </div>
  )
}
