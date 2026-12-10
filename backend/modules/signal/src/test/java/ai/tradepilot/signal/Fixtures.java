package ai.tradepilot.signal;

import ai.tradepilot.analysis.indicator.IndicatorSnapshot;
import ai.tradepilot.common.domain.Instrument;
import java.math.BigDecimal;

/** Shared test values for the signal module. */
public final class Fixtures {

  private Fixtures() {}

  /** Bitcoin perpetual: tick 0.5, 0.001 BTC per contract. */
  public static final Instrument BTC =
      new Instrument(
          27L, "BTCUSD", "perpetual_futures", new BigDecimal("0.5"), new BigDecimal("0.001"), true);

  /**
   * Indicators at a close of 96,000 with ATR 400, a swing low of 95,500 and a swing high of {@code
   * swingHigh}.
   */
  public static IndicatorSnapshot snapshot(double swingHigh) {
    return snapshot(swingHigh, 95500);
  }

  /**
   * Indicators at a close of 96,000 with ATR 400 and the given swing levels; the structure pivots
   * (ADR-0029) sit on the same levels.
   */
  public static IndicatorSnapshot snapshot(double swingHigh, double swingLow) {
    return new IndicatorSnapshot(
        96000, 95800, 95000, 90000, 0.4, 58, 120, 100, 20, 30, 28, 14, 400, 0.42, 55, 2.1, 40, 0.7,
        1.3, swingHigh, swingLow, 1.1, 0.1, swingLow, swingHigh, swingHigh, swingLow);
  }
}
