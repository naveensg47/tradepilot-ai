package ai.tradepilot.analysis.priceaction;

/**
 * A price where orders are likely to sit.
 *
 * @param price the level
 * @param kind where it comes from
 */
public record KeyLevel(double price, LevelKind kind) {

  /** Returns, for example, "yesterday's low 4180.5". */
  public String plain() {
    return kind.plain() + " " + PriceText.of(price);
  }
}
