package ai.tradepilot.backtest.research.health;

/** How an adopted strategy is doing on the newest months (ADR-0067). */
public enum HealthStatus {
  /** Still making money after costs. */
  HEALTHY,
  /** Too few signals lately to judge; nothing is done. */
  QUIET,
  /** Flat or losing lately, or well below what its search promised. */
  WEAKENING,
  /** Losing clearly, or fallen deeper than its search said was likely. */
  BROKEN;

  /**
   * The worse of two statuses.
   *
   * @param other another status
   * @return the worse one
   */
  public HealthStatus worse(HealthStatus other) {
    return other.ordinal() > ordinal() ? other : this;
  }

  /**
   * Returns {@code true} when the check should look for a replacement.
   *
   * @return weakening or broken
   */
  public boolean needsAction() {
    return this == WEAKENING || this == BROKEN;
  }
}
