/**
 * Checks, one plain line each with a tick or a cross.
 *
 * @param labels shown name of each check code
 */
export function CheckList({
  checks,
  labels,
}: {
  checks: readonly { code: string; passed: boolean; detail: string }[]
  labels: Readonly<Record<string, string>>
}) {
  return (
    <ul className="space-y-0.5 text-xs">
      {checks.map((c) => (
        <li key={c.code} className="flex gap-2">
          <span
            aria-label={c.passed ? 'passed' : 'not passed'}
            className={c.passed ? 'text-emerald-300' : 'text-rose-300'}
          >
            {c.passed ? '✓' : '✗'}
          </span>
          <span className="text-slate-300">
            <span className="font-medium">{labels[c.code] ?? c.code}.</span>{' '}
            <span className="text-slate-400">{c.detail}.</span>
          </span>
        </li>
      ))}
    </ul>
  )
}
