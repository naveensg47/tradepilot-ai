import { NavLink } from 'react-router'
import { useAutopilotStatus } from '../hooks/useAutopilotStatus'
import { useMarketHours } from '../hooks/useMarketHours'
import { useNow } from '../hooks/useNow'
import { formatClock, TONE_CLASS } from '../lib/discipline'
import { stateBadge } from '../lib/rightNow'

/** Closed markets are neither good nor bad news, so the badge is grey then. */
const CLOSED_CLASS = 'border-slate-600 bg-slate-800 text-slate-200'

/**
 * The autopilot's state in the top bar ("Ready to trade", "Taking a break", "Done for today"…, or
 * "Closed until Mon 04:30" while every market is closed, ADR-0162),
 * linking to the Autopilot page, and "Asleep until 07:00" while sleep mode's safer limits apply
 * (ADR-0052). Hidden until the status has loaded.
 */
export function AutopilotStatusPill() {
  const status = useAutopilotStatus()
  const hours = useMarketHours()
  const now = useNow(30_000)
  if (!status.data || hours.loading) {
    return null
  }
  const { reasons, sleep } = status.data
  const badge = stateBadge(status.data, hours, now)
  return (
    <span className="flex items-center gap-2">
      <NavLink
        to="/autopilot"
        title={
          reasons.join(' ') ||
          (badge.tone === 'closed' ? 'The autopilot waits for the markets' : 'Trading allowed')
        }
        className={`rounded-full border px-3 py-0.5 text-xs font-semibold whitespace-nowrap ${badge.tone === 'closed' ? CLOSED_CLASS : TONE_CLASS[badge.tone]}`}
      >
        {badge.label}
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
