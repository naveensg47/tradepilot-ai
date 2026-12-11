package ai.tradepilot.signal.priceaction;

import ai.tradepilot.analysis.priceaction.CandleSignal;
import ai.tradepilot.analysis.priceaction.KeyLevel;
import ai.tradepilot.analysis.priceaction.MarketStructure;
import ai.tradepilot.analysis.priceaction.PriceActionRead;
import ai.tradepilot.analysis.priceaction.PriceActionSetup;
import ai.tradepilot.analysis.priceaction.Structure;
import ai.tradepilot.analysis.priceaction.StructureBreak;
import java.util.List;
import java.util.Locale;

/**
 * The price action read stored with a decision (column {@code analysis_run.price_action}, Flyway
 * V22) and told to the AI: the chart's structure, last candle, nearest key levels, the setup if
 * any, and the structure of one bigger candle size.
 *
 * @param structure rising, falling or sideways on the style's candles
 * @param lastBreak what the last candle did to the structure
 * @param lastSwingHigh latest swing high, 0 when none
 * @param lastSwingLow latest swing low, 0 when none
 * @param lastCandle shape of the last candle
 * @param above key levels above, nearest first
 * @param below key levels below, nearest first
 * @param atr average candle range
 * @param setup the setup the chart offers, or {@code null}
 * @param higherTimeframe the bigger size's code, for example {@code 1h}
 * @param higherStructure the bigger size's structure, or {@code null} when not enough candles
 */
public record PriceActionSnapshot(
    Structure structure,
    StructureBreak lastBreak,
    double lastSwingHigh,
    double lastSwingLow,
    CandleSignal lastCandle,
    List<KeyLevel> above,
    List<KeyLevel> below,
    double atr,
    PriceActionSetup setup,
    String higherTimeframe,
    Structure higherStructure) {

  /** Copies the lists. */
  public PriceActionSnapshot {
    above = above == null ? List.of() : List.copyOf(above);
    below = below == null ? List.of() : List.copyOf(below);
  }

  /**
   * Builds the snapshot from a read.
   *
   * @param read the read of the style's candles
   * @param higherTimeframe the bigger size's code
   * @param higher the bigger size's structure, or {@code null}
   * @return the snapshot
   */
  public static PriceActionSnapshot of(
      PriceActionRead read, String higherTimeframe, MarketStructure higher) {
    MarketStructure s = read.structure();
    return new PriceActionSnapshot(
        s.trend(),
        s.lastBreak(),
        s.lastSwingHigh(),
        s.lastSwingLow(),
        read.lastCandle(),
        read.above(),
        read.below(),
        read.atr(),
        read.setup().orElse(null),
        higherTimeframe,
        higher == null || higher.lastSwingHigh() == 0 ? null : higher.trend());
  }

  /**
   * The read as plain lines for the AI.
   *
   * @return several lines, each starting with "- "
   */
  public String describe() {
    PriceActionRead read =
        new PriceActionRead(
            new MarketStructure(structure, lastBreak, lastSwingHigh, lastSwingLow),
            lastCandle,
            above,
            below,
            atr,
            java.util.Optional.ofNullable(setup));
    String higher =
        higherStructure == null
            ? "- %s structure: not enough candles%n".formatted(higherTimeframe)
            : String.format(
                Locale.ROOT, "- %s structure: %s%n", higherTimeframe, higherStructure.plain());
    return read.describe() + higher;
  }
}
