import type { CalendarEvent } from '../api/autopilotTypes'

/** Colour tone of the market mood. */
export type MoodTone = 'fear' | 'neutral' | 'greed'

/** Text colour per mood tone. */
export const MOOD_TONE_CLASS: Readonly<Record<MoodTone, string>> = {
  fear: 'text-rose-300',
  neutral: 'text-slate-200',
  greed: 'text-emerald-300',
}

/** Bar colour per mood tone, for the 0-100 meter. */
export const MOOD_BAR_CLASS: Readonly<Record<MoodTone, string>> = {
  fear: 'bg-rose-400',
  neutral: 'bg-slate-400',
  greed: 'bg-emerald-400',
}

/**
 * Plain words for a Fear and Greed value, with what it usually means for a trader. The bands match
 * the provider's: 0-24 extreme fear, 25-44 fear, 45-55 neutral, 56-75 greed, 76-100 extreme greed.
 *
 * @param value index value 0-100
 */
export function moodOf(value: number): { label: string; tone: MoodTone; hint: string } {
  if (value < 25) {
    return {
      label: 'Extreme fear',
      tone: 'fear',
      hint: 'People are scared. Sharp drops are common, and so are sudden bounces.',
    }
  }
  if (value < 45) {
    return { label: 'Fear', tone: 'fear', hint: 'People are nervous and selling more than buying.' }
  }
  if (value <= 55) {
    return { label: 'Neutral', tone: 'neutral', hint: 'No strong mood either way.' }
  }
  if (value <= 75) {
    return { label: 'Greed', tone: 'greed', hint: 'People are keen to buy.' }
  }
  return {
    label: 'Extreme greed',
    tone: 'greed',
    hint: 'People are very keen to buy. Late buyers often get caught when it turns.',
  }
}

/**
 * Says how far away an event is, for example "in 2 h 10 min" or "now".
 *
 * @param iso event time
 * @param nowMillis current time, injectable for tests
 */
export function timeUntil(iso: string, nowMillis = Date.now()): string {
  const minutes = Math.round((Date.parse(iso) - nowMillis) / 60_000)
  if (Number.isNaN(minutes)) {
    return '—'
  }
  if (minutes <= 0) {
    return 'now'
  }
  if (minutes < 60) {
    return `in ${minutes} min`
  }
  const hours = Math.floor(minutes / 60)
  if (hours >= 48) {
    return `in ${Math.floor(hours / 24)} days`
  }
  const rest = minutes % 60
  return rest === 0 ? `in ${hours} h` : `in ${hours} h ${rest} min`
}

/** Short label for where a calendar event came from. */
export function eventSourceLabel(source: CalendarEvent['source']): string {
  return source === 'FEED' ? 'Automatic' : 'Added by you'
}

/** Where the automatic news calendar comes from. */
export const CALENDAR_ATTRIBUTION = {
  text: 'Calendar: Forex Factory',
  url: 'https://www.forexfactory.com/calendar',
} as const

/** Shown when there is nothing to tell, so an empty panel is not mistaken for an error. */
export const NO_NEWS_TEXT = 'No recent headlines about this market. That is normal.'
