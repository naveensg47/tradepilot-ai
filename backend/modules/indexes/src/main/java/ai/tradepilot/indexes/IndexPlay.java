package ai.tradepilot.indexes;

/** What a trade holds: which options are bought and sold for a direction. */
public enum IndexPlay {
  /** Buys one option at the price. */
  BUY_OPTION(0, "Buys the option"),
  /** Sells the option on the other side and buys one 1% further out, which caps the loss. */
  SELL_SPREAD(0.01, "Sells a spread on the other side"),
  /** Buys an option and sells one 2% further out, which makes it cheaper. */
  BUY_SPREAD(0.02, "Buys a spread");

  private final double width;
  private final String words;

  /**
   * @param width distance between the two options as a share of the index, 0 for one option
   * @param words what it does, in plain words
   */
  IndexPlay(double width, String words) {
    this.width = width;
    this.words = words;
  }

  /** Distance between the two options as a share of the index. */
  double width() {
    return width;
  }

  /** What it does, in plain words. */
  String words() {
    return words;
  }

  /** What the built-in rule of a trade type holds (ADR-0198). */
  static IndexPlay of(PaperType type) {
    return switch (type) {
      case SCALP -> BUY_OPTION;
      case INTRADAY -> SELL_SPREAD;
      case SWING -> BUY_SPREAD;
    };
  }
}
