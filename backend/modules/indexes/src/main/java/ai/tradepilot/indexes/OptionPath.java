package ai.tradepilot.indexes;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * What a trade's options were worth, minute by minute (ADR-0213).
 *
 * @param minutes oldest first
 */
public record OptionPath(List<Minute> minutes) {

  /** Copies the list. */
  public OptionPath {
    minutes = List.copyOf(minutes);
  }

  /**
   * One minute.
   *
   * @param at when the minute was over, so when its prices were known
   * @param prices price of each option when closed now, in the order of the trade's legs
   * @param net rupees won or lost after charges when closed now
   */
  public record Minute(Instant at, List<BigDecimal> prices, BigDecimal net) {}
}
