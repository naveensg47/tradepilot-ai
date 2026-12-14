import { NavLink } from 'react-router'
import { useAutopilotStatus } from '../hooks/useAutopilotStatus'
import { formatClock, STATE_LABELS, stateTone, TONE_CLASS } from '../lib/discipline'

/**
 * The autopilot's state in the top bar ("Ready to trade", "Taking a break", "Done for today"…),
 * linking to the Autopilot page, and "Asleep until 07:00" while sleep mode's safer limits apply
 * (ADR-0052). Hidden until the status has loaded.
 */
export function AutopilotStatusPill() {
  const status = useAutopilotStatus()
  if (!status.data) {
    return null
  }
  const { state, reasons, sleep } = status.data
  return (
    <span className="flex items-center gap-2">
      <NavLink
        to="/autopilot"
        title={reasons.join(' ') || 'Trading allowed'}
        className={`rounded-full border px-3 py-0.5 text-xs font-semibold ${TONE_CLASS[stateTone(state)]}`}
      >
        {STATE_LABELS[state]}
      </NavLink>
      {sleep?.asleep && (
        <NavLink
          to="/settings/sleep"
          title="Sleep mode: half risk, one trade at a time, only unusual alerts"
          className="rounded-full border border-indigo-500/40 bg-indigo-500/15 px-3 py-0.5 text-xs font-semibold whitespace-nowrap text-indigo-200"
        >
          😴 Asleep until {formatClock(sleep.until)}
        </NavLink>
      )}
    </span>
  )
}
