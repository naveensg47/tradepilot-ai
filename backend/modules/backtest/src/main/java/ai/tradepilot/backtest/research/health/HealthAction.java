package ai.tradepilot.backtest.research.health;

/** What a health check did about an adopted strategy (ADR-0067). */
public enum HealthAction {
  /** Nothing: it is fine, too quiet to judge, or no better strategy was found yet. */
  NONE,
  /** A focused search found a strategy that passed every check; it was adopted instead. */
  REPLACED,
  /** It broke and nothing better was found, so it was stopped; the AI reads the market alone. */
  RETIRED,
  /** A better strategy was found, but adapting on its own is off: the trader decides. */
  SUGGESTED
}
