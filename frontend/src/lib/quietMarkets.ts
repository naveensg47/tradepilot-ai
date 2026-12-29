import type { HolidayStatus } from '../api/autopilotTypes'
import type { MarketClosure } from '../api/insightsTypes'
import type { HolidayMode } from '../api/quietMarketsTypes'
import { assetName } from './decisions'

/** The holiday guard's choices, in the order shown, with what each one does. */
export const HOLIDAY_CHOICES: readonly { mode: HolidayMode; label: string; hint: string }[] = [
  {
    mode: 'AUTO',
    label: 'Automatic (recommended)',
    hint: 'No new trades on Christmas Day and New Year’s Day, half size on the quieter days around them.',
  },
  {
    mode: 'HALF_SIZE',
    label: 'Always half size',
    hint: 'Keeps trading on every holiday, at half size.',
  },
  { mode: 'PAUSE', label: 'Always pause', hint: 'No new trades on any holiday in the list.' },
  { mode: 'OFF', label: 'Off', hint: 'Trades as on any other day.' },
]

/**
 * What the guard does on a holiday, in a few words.
 *
 * @param action the holiday's action
 */
export function holidayActionText(action: HolidayStatus['action']): string {
  return action === 'PAUSE' ? 'No new trades' : 'Half size'
}

/**
 * A day and time in the viewer's own time zone, for example "Fri 25 Dec, 00:15".
 *
 * @param iso ISO-8601 time
 */
export function formatDayTime(iso: string): string {
  const at = new Date(iso)
  const day = at.toLocaleDateString('en-GB', { weekday: 'short', day: 'numeric', month: 'short' })
  const time = at.toLocaleTimeString([], { hour: '2-digit', minute: '2-digit', hour12: false })
  return `${day.replace(',', '')}, ${time}`
}

/**
 * One line on the holiday running now, or null on a normal day or an older server.
 *
 * @param holiday the status's holiday
 */
export function holidayLine(holiday: HolidayStatus | null | undefined): string | null {
  if (!holiday) {
    return null
  }
  const until = formatDayTime(holiday.endsAt)
  const name = holiday.name.charAt(0).toUpperCase() + holiday.name.slice(1)
  return holiday.action === 'PAUSE'
    ? `${name}: markets are thin, so no new trades until ${until}. Open trades are still looked after.`
    : `${name}: markets are thin, so new trades use half size until ${until}.`
}

/**
 * What a closed market means, in one line per reason and reopening, for example "Bitcoin and Gold:
 * closed for Christmas Day. The AI does not look for trades until Mon 28 Dec, 04:30."
 *
 * @param closures the markets closed now
 */
export function closureLines(closures: readonly MarketClosure[]): string[] {
  const groups = new Map<string, MarketClosure[]>()
  for (const c of closures) {
    const key = `${c.holiday}|${c.reopensAt}`
    groups.set(key, [...(groups.get(key) ?? []), c])
  }
  return [...groups.values()].map((group) => {
    const names = group.map((c) => assetName(c.symbol)).join(' and ')
    const { holiday, reopensAt } = group[0]
    const until = reopensAt ? ` until ${formatDayTime(reopensAt)}` : ' for now'
    return `${names}: closed for ${holiday ?? 'the weekend'}. The AI does not look for trades${until}.`
  })
}
