package ai.tradepilot.risk.quality;

/**
 * How good a setup is, for sizing only (ADR-0064). It never decides whether a trade is taken: the
 * AI and the discipline layer do that. It only decides how much of the per-trade risk the trade
 * gets.
 */
public enum SetupGrade {

  /** High AI conviction, strong checklist score and the bigger trend agreeing: full risk. */
  A_PLUS("A+ setup", "full size"),

  /** Any other trade the discipline layer allows: a share of the risk (half by default). */
  STANDARD("Weaker setup", "half size");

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
   * @return the size in plain words at the default share, for example {@code half size}
   */
  public String sizeWords() {
    return sizeWords;
  }
}
