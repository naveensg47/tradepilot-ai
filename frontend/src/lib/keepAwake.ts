import type { KeepAwakeStatus } from '../api/autopilotTypes'
import { formatDayTime } from './quietMarkets'

const DAY_MS = 24 * 60 * 60 * 1000

/**
 * The chip on whether the Mac is kept awake, or null when there is nothing to say (the autopilot is
 * stopped, the app is not on a Mac, or the server is older).
 *
 * @param status the status's keep-awake part
 */
export function awakeChip(
  status: KeepAwakeStatus | undefined,
): { ok: boolean; text: string } | null {
  switch (status?.state) {
    case 'ON':
      return { ok: true, text: 'Keeping your Mac awake while the lid is open' }
    case 'FAILED':
      return { ok: false, text: 'Your Mac may fall asleep and stop the autopilot' }
    case 'SWITCHED_OFF':
      return { ok: false, text: 'Keep awake is off: your Mac may fall asleep' }
    default:
      return null
  }
}

/**
 * One line on a sleep that ended in the last 24 hours, or null.
 *
 * @param status the status's keep-awake part
 * @param now current time in milliseconds
 */
export function lastSleepLine(status: KeepAwakeStatus | undefined, now: number): string | null {
  const sleep = status?.lastSleep
  if (!sleep || now - Date.parse(sleep.to) > DAY_MS) {
    return null
  }
  const minutes = Math.max(1, Math.round(sleep.seconds / 60))
  const length =
    minutes < 60 ? `${minutes} min` : `${Math.floor(minutes / 60)} h ${minutes % 60} min`
  return `Your Mac slept for ${length} between ${formatDayTime(sleep.from)} and ${formatDayTime(sleep.to)}. The autopilot was stopped while it slept.`
}
