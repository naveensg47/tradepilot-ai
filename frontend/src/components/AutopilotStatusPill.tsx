import { NavLink } from 'react-router'
import { useAutopilotStatus } from '../hooks/useAutopilotStatus'
import { STATE_LABELS, stateTone, TONE_CLASS } from '../lib/discipline'

/**
 * The autopilot's state in the top bar ("Ready to trade", "Taking a break", "Done for today"…),
 * linking to the Autopilot page. Hidden until the status has loaded.
 */
export function AutopilotStatusPill() {
  const status = useAutopilotStatus()
  if (!status.data) {
    return null
  }
  const { state, reasons } = status.data
  return (
    <NavLink
      to="/autopilot"
      title={reasons.join(' ') || 'Trading allowed'}
      className={`rounded-full border px-3 py-0.5 text-xs font-semibold ${TONE_CLASS[stateTone(state)]}`}
    >
      {STATE_LABELS[state]}
    </NavLink>
  )
}
