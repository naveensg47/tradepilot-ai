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
  /**
   * Whether this account may change the alerts and send a test (R13): only the account whose phone
   * gets them. Missing from older servers, which allowed every account.
   */
  canChange?: boolean
  /** Which Telegram settings are filled in, as yes or no only (R13). */
  setup?: AlertSetup
}

/** Telegram set-up as yes or no; never the token or chat id (R13). */
export interface AlertSetup {
  botTokenSet: boolean
  chatIdSet: boolean
  /** Phone commands (/status, /panic) are switched on. */
  commandsOn: boolean
}
