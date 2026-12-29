import { afterPickingText } from '../lib/afterPicking'
import type { Slot } from '../lib/strategySlots'

/**
 * Says next to "Passed every check" how such picks did afterwards (ADR-0147), so the label does not
 * promise too much. Information only: it changes nothing the autopilot does.
 */
export function AfterPickingNote({ slot }: { slot: Slot }) {
  const text = afterPickingText(slot.symbol, slot.style)
  if (!text) {
    return null
  }
  return (
    <aside
      aria-label="After picking"
      className="rounded-lg border border-amber-500/30 bg-amber-500/5 p-3 text-sm text-slate-300"
    >
      <p>
        <span className="font-medium text-amber-200">“Passed every check” is not proof.</span>{' '}
        {text.summary}
      </p>
      {text.detail && (
        <details className="mt-1 text-xs text-slate-400">
          <summary className="cursor-pointer">How this was measured</summary>
          <p className="mt-1">{text.detail}</p>
        </details>
      )}
    </aside>
  )
}
