/** One alert kind in Settings › Alerts (ADR-0050). */
export interface AlertItem {
  /** Stable key, for example tradeOpened. */
  key: string
  /** Short name, for example "Trade opened". */
  label: string
  /** One plain sentence about when it is sent. */
  description: string
  /** Whether it is sent. */
  enabled: boolean
}

/** GET /api/v1/alerts/settings. */
export interface AlertSettings {
  /** Alerts are switched on in the server configuration. */
  enabled: boolean
  /** A Telegram bot token and chat id are set in .env. */
  configured: boolean
  /** Every alert kind, in a fixed order. */
  alerts: AlertItem[]
}
