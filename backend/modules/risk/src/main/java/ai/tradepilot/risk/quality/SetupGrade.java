package ai.tradepilot.risk.quality;

/**
 * How good a setup is, for sizing only (ADR-0064). It never decides whether a trade is taken: the
 * AI and the discipline layer do that. It only decides how much of the per-trade risk the trade
 * gets.
 */
public enum SetupGrade {

  /** High AI conviction, strong checklist score and the bigger trend agreeing: full risk. */
  A_PLUS("A+ setup", "full size"),

  /**
   * Any other trade the discipline layer allows: a share of the risk (the configured {@code
   * weaker-share}, half by default).
   */
  STANDARD("Weaker setup", "a share of the usual size"),

  /**
   * Sizing by setup quality is switched off, so the setup was not graded and takes the usual
   * per-trade risk. Kept apart from {@link #A_PLUS} so a switched-off grade never reads as an A+
   * setup (IR-08).
   */
  UNGRADED("Not graded", "the usual size");

  private final String label;
  private final String sizeWords;

  SetupGrade(String label, String sizeWords) {
    this.label = label;
    this.sizeWords = sizeWords;
  }

  /**
   * @return the grade in plain words, for example {@code A+ setup}
   */
  public String label() {
    return label;
  }

  /**
   * @return the size in plain words, without a number, for example {@code the usual size}; the
   *     actual risk comes from the stored check, never from the grade
   */
  public String sizeWords() {
    return sizeWords;
  }
}
