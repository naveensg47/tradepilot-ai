import { getAuthJson, requestJson } from './http'
import type { AlertSettings, DeliveryHealth } from './alertsTypes'

const ALERTS_API = '/api/v1/alerts'

/** Every Telegram alert kind, whether it is on, and whether Telegram is set up (ADR-0050). */
export function fetchAlertSettings(): Promise<AlertSettings> {
  return getAuthJson<AlertSettings>(`${ALERTS_API}/settings`)
}

/**
 * Switches alert kinds on or off; kinds left out keep their value.
 *
 * @param values new value per alert key, for example { readyArmed: true }
 */
export function updateAlertSettings(values: Record<string, boolean>): Promise<AlertSettings> {
  return requestJson<AlertSettings>(`${ALERTS_API}/settings`, {
    method: 'PUT',
    auth: true,
    body: { values },
  })
}

/** Sends a test message to the trader's Telegram, whatever the switches say. */
export function sendTestAlert(): Promise<{ sent: boolean }> {
  return requestJson<{ sent: boolean }>(`${ALERTS_API}/test`, { method: 'POST', auth: true })
}

/**
 * How Telegram delivery has gone since the server started (U15). Only the alert account may read
 * it; others get 403. Older servers answer 404.
 */
export function fetchAlertDelivery(): Promise<DeliveryHealth> {
  return getAuthJson<DeliveryHealth>(`${ALERTS_API}/delivery`)
}
