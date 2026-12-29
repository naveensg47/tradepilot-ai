package ai.tradepilot.analysis.tradereview;

/**
 * The main reason a trade ended as it did (ADR-0135). A short fixed list, so the same mistake can
 * be counted over many trades. A losing trade with nothing wrong in it is {@link #NORMAL_LOSS}:
 * without that choice every loss would be called a mistake.
 */
public enum TradeCause {
  /** The plan was right and the trade earned what it was made for. */
  WORKED_AS_PLANNED("the plan worked"),
  /** It won, but not for the reason it was taken. */
  LUCKY_WIN("won by luck"),
  /** A sound plan that did not work this time. */
  NORMAL_LOSS("a fair try that lost"),
  /** The price went the other way from the start. */
  WRONG_DIRECTION("wrong direction"),
  /** Right side, but entered too early or too late. */
  BAD_TIMING("entered too early or too late"),
  /** An ordinary pullback hit the stop. */
  STOP_TOO_CLOSE("stop too close"),
  /** The move came but ended before the target. */
  TARGET_TOO_FAR("target too far"),
  /** Closed, or stopped at a moved stop, while the plan was still good. */
  LEFT_TOO_EARLY("left too early"),
  /** News moved the price. */
  NEWS_MOVE("moved by news"),
  /** The price gained but the fees were larger. */
  COSTS_ATE_IT("fees took the gain");

  private final String text;

  TradeCause(String text) {
    this.text = text;
  }

  /**
   * The cause in plain words.
   *
   * @return for example "stop too close"
   */
  public String text() {
    return text;
  }

  /**
   * Whether this points at something the AI could do better next time.
   *
   * @return {@code false} for a trade that worked and for an ordinary loss
   */
  public boolean mistake() {
    return this != WORKED_AS_PLANNED && this != NORMAL_LOSS;
  }
}
