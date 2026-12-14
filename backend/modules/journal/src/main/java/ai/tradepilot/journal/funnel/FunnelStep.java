package ai.tradepilot.journal.funnel;

/** The steps of the opportunity funnel, in order (ADR-0063). */
public enum FunnelStep {
  /** AI reads of the market (not counting stored firings of ready trades). */
  READS("AI reads"),
  /** Ready trades the AI left on its trade map (re-entries after a wick are not counted). */
  IDEAS("Trade-map ideas"),
  /** Ideas whose trigger the price reached. */
  TRIGGERED("Ideas that reached their trigger"),
  /** Signals made, from a read entering at once or a fired idea. */
  SIGNALS("Signals"),
  /** Signals the pre-trade check allowed for the account. */
  ALLOWED("Allowed by the safety checks"),
  /** Orders sent to Delta (not counting those rejected). */
  SENT("Orders sent"),
  /** Entries that filled. */
  FILLED("Entries filled"),
  /** Closed trades that made money after fees. */
  WON("Closed with a profit");

  private final String label;

  FunnelStep(String label) {
    this.label = label;
  }

  /** The plain-language name. */
  public String label() {
    return label;
  }
}
