package ai.tradepilot.signal.timeframe;

import ai.tradepilot.common.domain.Timeframe;
import java.time.Instant;
import java.util.Objects;

/**
 * Table {@code signal_timeframe}: why it exists. The trader chooses the candle size each instrument
 * is analysed on; the pipeline reads it at every close, so a change applies from the next close of
 * the new size. One row per instrument once chosen.
 *
 * @param symbol instrument symbol, for example {@code BTCUSD}
 * @param timeframe chosen candle size
 * @param changedAt when it was chosen; {@code null} when no one has chosen and the default applies
 */
public record SignalTimeframeChoice(String symbol, Timeframe timeframe, Instant changedAt) {

  /** Validates the required fields. */
  public SignalTimeframeChoice {
    Objects.requireNonNull(symbol, "symbol");
    Objects.requireNonNull(timeframe, "timeframe");
  }

  /**
   * Tells whether this is the configured default rather than someone's choice.
   *
   * @return {@code true} when nobody has chosen yet
   */
  public boolean isDefault() {
    return changedAt == null;
  }
}
