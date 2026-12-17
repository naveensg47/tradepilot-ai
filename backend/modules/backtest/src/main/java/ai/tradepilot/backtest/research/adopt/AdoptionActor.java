package ai.tradepilot.backtest.research.adopt;

/** Who adopted or retired a strategy (R14). */
public enum AdoptionActor {
  /** The trader, in the app. */
  TRADER,
  /** The daily strategy health check (ADR-0067). */
  HEALTH_CHECK
}
