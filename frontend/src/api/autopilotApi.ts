import { withRange, type TimeRange } from './timeRange'
import type { AfterNewsResponse } from './afterNewsTypes'
import { getAuthJson, requestJson } from './http'
import type {
  AutopilotStatus,
  CalendarEvent,
  NewsImpact,
  NewsOutlook,
  CloseTradeResult,
  DisciplineSettingsResponse,
  ExchangeAccount,
  KillSummary,
  OpeningBellResponse,
  PreTradeCheck,
  Trade,
  TradeDetail,
  TradingMode,
  TradingModeInfo,
  WhyNoTrades,
} from './autopilotTypes'
import { venueParam, type Venue } from './venueApi'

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
 * @param range only checks made in this range
 */
export function fetchPreTradeChecks(limit = 50, range: TimeRange = {}): Promise<PreTradeCheck[]> {
  const query = withRange(new URLSearchParams({ limit: String(limit) }), range)
  return getAuthJson<PreTradeCheck[]>(`${AUTOPILOT_API}/checks?${query}`)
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

/** What each kind of US news did to bitcoin and gold since 2024, the biggest mover first. */
export function fetchNewsImpact(): Promise<NewsImpact[]> {
  return getAuthJson<NewsImpact[]>('/api/v1/calendar/impact')
}

/** Coming news with a forecast, and what a result above or below it usually did to prices. */
export function fetchNewsOutlook(): Promise<NewsOutlook[]> {
  return getAuthJson<NewsOutlook[]>('/api/v1/calendar/outlook')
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

/** Where allowed trades go, and whether real testnet orders are possible. */
export function fetchTradingMode(): Promise<TradingModeInfo> {
  return getAuthJson<TradingModeInfo>(`${AUTOPILOT_API}/mode`)
}

/**
 * Switches between practice and real testnet orders, at once. Refused (409) with a plain reason
 * when real orders are not possible.
 *
 * @param mode the new mode
 */
export function setTradingMode(mode: TradingMode): Promise<TradingModeInfo> {
  return requestJson<TradingModeInfo>(`${AUTOPILOT_API}/mode`, {
    method: 'PUT',
    body: { mode },
    auth: true,
  })
}

/**
 * Real trades the autopilot sent to Delta, newest first.
 *
 * @param limit newest rows, at most 200
 * @param range only trades that finished in this range, plus every trade still running
 * @param venue only finished trades of this Delta account; both when left out
 */
export function fetchTrades(limit = 50, range: TimeRange = {}, venue?: Venue): Promise<Trade[]> {
  const query = withRange(new URLSearchParams({ limit: String(limit) }), range)
  return getAuthJson<Trade[]>(`${AUTOPILOT_API}/trades?${query}${venueParam(venue)}`)
}

/** A moment no trade can have finished after. */
const FAR_AHEAD = '2100-01-01T00:00:00Z'

/**
 * Only the trades that are running, newest first. The list endpoint always adds running trades to a
 * range, so a range in which nothing finished leaves just those. Asking for "the newest 20" instead
 * would lose a multi-day trade as soon as 20 newer orders exist.
 */
export function fetchRunningTrades(): Promise<Trade[]> {
  return fetchTrades(200, { from: FAR_AHEAD })
}

/**
 * One trade with every step it went through.
 *
 * @param id trade id
 */
export function fetchTrade(id: number): Promise<TradeDetail> {
  return getAuthJson<TradeDetail>(`${AUTOPILOT_API}/trades/${id}`)
}

/**
 * Closes one trade by hand: an open position at market, a waiting entry by cancelling it.
 * The trade shows Closed once Delta confirms, within about 20 seconds.
 *
 * @param id trade id
 */
export function closeTrade(id: number): Promise<CloseTradeResult> {
  return requestJson<CloseTradeResult>(`${AUTOPILOT_API}/trades/${id}/close`, {
    method: 'POST',
    auth: true,
  })
}

/** Balance, positions and open orders, read live from Delta. */
export function fetchExchangeAccount(): Promise<ExchangeAccount> {
  return getAuthJson<ExchangeAccount>(`${AUTOPILOT_API}/exchange`)
}

/**
 * The "Why no trades?" report (ADR-0029).
 *
 * @param hours window length, 1 to 336
 */
export function fetchWhyNoTrades(hours = 72): Promise<WhyNoTrades> {
  return getAuthJson<WhyNoTrades>(`${AUTOPILOT_API}/why-no-trades?hours=${hours}`)
}

/** Today's London and New York opens per instrument, with ranges and setups (ADR-0074). */
export function fetchOpeningBell(): Promise<OpeningBellResponse> {
  return getAuthJson<OpeningBellResponse>(`${AUTOPILOT_API}/opening-bell`)
}

/** The high-impact releases around now and what price did after each (ADR-0078). */
export function fetchAfterNews(): Promise<AfterNewsResponse> {
  return getAuthJson<AfterNewsResponse>(`${AUTOPILOT_API}/after-news`)
}
