import type { DeliveryHealth } from '../api/alertsTypes'

/** How delivery looks, in one word the page can colour and say. */
export type DeliveryState = 'OK' | 'PROBLEM' | 'NOTHING_YET' | 'OFF'

/**
 * Sums up Telegram delivery (R18, U15): a problem when the last failure is newer than the last
 * successful send, nothing yet when no alert went out since the server started.
 *
 * @param h the delivery health
 */
export function deliveryState(h: DeliveryHealth): DeliveryState {
  if (!h.ready) return 'OFF'
  const sent = h.lastSentAt ? Date.parse(h.lastSentAt) : -Infinity
  const failed = h.lastFailedAt ? Date.parse(h.lastFailedAt) : -Infinity
  if (failed > sent) return 'PROBLEM'
  return h.lastSentAt ? 'OK' : 'NOTHING_YET'
}

/**
 * The plain sentences shown under "Delivery" (U15): the headline, the failure if any, and a chart
 * that was replaced by text, which the spec asks to be explicit.
 *
 * @param h the delivery health
 * @param when formats a time for people
 */
export function deliveryLines(h: DeliveryHealth, when: (iso: string) => string): string[] {
  const lines: string[] = []
  const state = deliveryState(h)
  if (state === 'OFF') {
    lines.push('Alerts cannot go out: Telegram is not set up or alerts are off on the server.')
  } else if (state === 'NOTHING_YET') {
    lines.push(`No alert has gone out since the app started (${when(h.since)}).`)
  } else if (h.lastSentAt) {
    lines.push(
      `Last alert reached Telegram ${when(h.lastSentAt)}. ${h.sent} sent since the app started.`,
    )
  }
  if (h.lastFailedAt && h.lastFailure) {
    lines.push(
      h.lastFailure === 'UNREACHABLE'
        ? `Telegram could not be reached ${when(h.lastFailedAt)}; the alert is tried again.`
        : `Telegram refused a message ${when(h.lastFailedAt)}. Check the bot token and chat id.`,
    )
  }
  if (h.lastChartFallbackAt && h.chartFallbacks > 0) {
    lines.push(
      `${h.chartFallbacks} chart${h.chartFallbacks === 1 ? ' was' : 's were'} refused by Telegram and sent as text only (last ${when(h.lastChartFallbackAt)}).`,
    )
  }
  return lines
}
