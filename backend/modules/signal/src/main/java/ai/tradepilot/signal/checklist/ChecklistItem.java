package ai.tradepilot.signal.checklist;

/**
 * The nine items of the pre-trade checklist with their fixed weights (ADR-0020). The weights add up
 * to 110 because news is n/a until Phase 3; an n/a item drops out of both sums, so adding news
 * later does not shift old scores. Items, weights and the minimum score belong to the strategy
 * version: changing them restarts the proof ladder (ADR-0014).
 */
public enum ChecklistItem {
  /** Direction agrees with the regime, or the market is ranging. */
  TREND("trend", 20),
  /** Reward-to-risk of at least 2.0; 1.5 to 2.0 counts half. */
  REWARD_TO_RISK("R:R", 15),
  /** AI conviction of at least 4 of 5. */
  AI_CONVICTION("AI", 15),
  /** Signal candle volume at least its 20-candle average. */
  VOLUME("volume", 10),
  /** Long: RSI below 70; short: RSI above 30, so the move is not already stretched. */
  MOMENTUM_ROOM("RSI", 10),
  /** Our side is not crowded: small funding, or funding pays our side. */
  FUNDING("funding", 10),
  /** Open interest rose together with price in the trade's direction. */
  OPEN_INTEREST("OI", 10),
  /** No high-impact event within the next two hours. */
  EVENT_CLEAR("event", 10),
  /** Sentiment not against the trade (Phase 3; n/a until then). */
  NEWS("news", 10);

  private final String label;
  private final int weight;

  /**
   * @param label short name used in the one-line score
   * @param weight points this item is worth
   */
  ChecklistItem(String label, int weight) {
    this.label = label;
    this.weight = weight;
  }

  /** Returns the short name used in the one-line score, for example {@code R:R}. */
  public String label() {
    return label;
  }

  /** Returns the points this item is worth. */
  public int weight() {
    return weight;
  }
}
