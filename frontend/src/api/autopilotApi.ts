import { getAuthJson, requestJson } from './http'
import type {
  AutopilotStatus,
  CalendarEvent,
  DisciplineSettingsResponse,
  KillSummary,
  PreTradeCheck,
} from './autopilotTypes'

const AUTOPILOT_API = '/api/v1/autopilot'
const DISCIPLINE_API = '/api/v1/discipline'
const CALENDAR_API = '/api/v1/calendar/events'

/** Where the account stands: state, reasons, meters, latency and recent events. */
export function fetchAutopilotStatus(): Promise<AutopilotStatus> {
  return getAuthJson<AutopilotStatus>(`${AUTOPILOT_API}/status`)
}

/** Presses the kill switch. Safe to call twice; returns what was closed and cancelled. */
export function pressKillSwitch(): Promise<KillSummary> {
  return requestJson<KillSummary>(`${AUTOPILOT_API}/kill`, { method: 'POST', auth: true })
}

/** Asks to trade again after a kill; it takes effect at the next daily reset. */
export function requestResume(): Promise<AutopilotStatus> {
  return requestJson<AutopilotStatus>(`${AUTOPILOT_API}/resume`, { method: 'POST', auth: true })
}

/**
 * The decision feed: each signal and whether the discipline layer let it through.
 *
 * @param limit newest rows, at most 200
 */
export function fetchPreTradeChecks(limit = 50): Promise<PreTradeCheck[]> {
  return getAuthJson<PreTradeCheck[]>(`${AUTOPILOT_API}/checks?limit=${limit}`)
}

/** The discipline limits in force and any waiting changes. */
export function fetchDisciplineSettings(): Promise<DisciplineSettingsResponse> {
  return getAuthJson<DisciplineSettingsResponse>(DISCIPLINE_API)
}

/**
 * Requests new limit values. Stricter values apply now; looser ones wait for the next reset.
 *
 * @param values new values by key, for example `{ dailyLossPct: 2 }`
 */
export function updateDisciplineSettings(
  values: Record<string, number>,
): Promise<DisciplineSettingsResponse> {
  return requestJson<DisciplineSettingsResponse>(DISCIPLINE_API, {
    method: 'PUT',
    body: { values },
    auth: true,
  })
}

/**
 * Upcoming (and the last day's) scheduled events.
 *
 * @param days how far ahead, 1 to 60
 */
export function fetchCalendarEvents(days = 14): Promise<CalendarEvent[]> {
  return getAuthJson<CalendarEvent[]>(`${CALENDAR_API}?days=${days}`)
}

/**
 * Adds a big news event; the autopilot pauses around high-impact ones.
 *
 * @param event title, ISO time and impact
 */
export function addCalendarEvent(event: {
  title: string
  eventTime: string
  impact: CalendarEvent['impact']
}): Promise<CalendarEvent> {
  return requestJson<CalendarEvent>(CALENDAR_API, { method: 'POST', body: event, auth: true })
}

/**
 * Removes an event. Refused (409) while its news pause is running.
 *
 * @param id event id
 */
export function deleteCalendarEvent(id: number): Promise<void> {
  return requestJson<void>(`${CALENDAR_API}/${id}`, { method: 'DELETE', auth: true })
}
