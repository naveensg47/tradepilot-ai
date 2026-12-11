package ai.tradepilot.analysis.priceaction;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * Everything the price action reader saw at one candle close.
 *
 * @param structure the market structure
 * @param lastCandle shape of the last closed candle
 * @param above key levels above the close, nearest first (at most three)
 * @param below key levels below the close, nearest first (at most three)
 * @param atr average candle range (14 candles), the yardstick for "near" and "big"
 * @param setup the setup the chart offers, if any
 */
public record PriceActionRead(
    MarketStructure structure,
    CandleSignal lastCandle,
    List<KeyLevel> above,
    List<KeyLevel> below,
    double atr,
    Optional<PriceActionSetup> setup) {

  /** Copies the lists. */
  public PriceActionRead {
    above = List.copyOf(above);
    below = List.copyOf(below);
    setup = setup == null ? Optional.empty() : setup;
  }

  /** Nothing to read (too few candles). */
  public static PriceActionRead empty() {
    return new PriceActionRead(
        MarketStructure.unknown(), CandleSignal.NONE, List.of(), List.of(), 0, Optional.empty());
  }

  /**
   * The read as plain lines for the AI prompt and the decision record.
   *
   * @return several lines, each starting with "- "
   */
  public String describe() {
    StringBuilder text = new StringBuilder(512);
    text.append("- structure: ").append(structure.plain()).append('\n');
    text.append("- last candle: ").append(lastCandle.plain()).append('\n');
    text.append("- levels above: ").append(join(above)).append('\n');
    text.append("- levels below: ").append(join(below)).append('\n');
    text.append(String.format(Locale.ROOT, "- average candle range: %s%n", PriceText.of(atr)));
    setup.ifPresent(s ->
        text.append(
            String.format(
                Locale.ROOT,
                "- setup: %s %s: %s (invalid beyond %s%s)%n",
                s.direction(),
                s.kind(),
                s.reason(),
                PriceText.of(s.stop()),
                s.target() > 0 ? ", next level " + PriceText.of(s.target()) : "")));
    return text.toString();
  }

  /** Joins levels, or "none". */
  private static String join(List<KeyLevel> levels) {
    return levels.isEmpty()
        ? "none nearby"
        : levels.stream().map(KeyLevel::plain).collect(Collectors.joining(", "));
  }
}
