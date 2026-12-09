package ai.tradepilot.common.domain;

import java.time.Instant;

/**
 * The crypto market's Fear and Greed Index (alternative.me): 0 is extreme fear, 100 extreme greed.
 * It is updated once a day and covers the whole crypto market, not one coin.
 *
 * @param value index value, 0 to 100
 * @param label the publisher's label, for example "Extreme Fear"
 * @param asOf the day the value belongs to
 */
public record FearGreed(int value, String label, Instant asOf) {

  /** Keeps the value in range. */
  public FearGreed {
    if (value < 0 || value > 100) {
      throw new IllegalArgumentException("Fear and Greed value must be 0-100, was " + value);
    }
  }
}
