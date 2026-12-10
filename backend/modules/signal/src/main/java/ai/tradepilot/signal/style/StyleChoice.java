package ai.tradepilot.signal.style;

import ai.tradepilot.common.domain.TradingStyle;
import java.time.Instant;
import java.util.Objects;

/**
 * Table {@code trading_style}: why it exists. The trader chooses how each instrument is traded
 * (Scalp, Intraday or Swing); the pipeline reads it at every candle close, so a change applies from
 * the next close of the new style's candle size. One row per instrument once chosen.
 *
 * @param symbol instrument symbol, for example {@code BTCUSD}
 * @param style chosen style
 * @param changedAt when it was chosen; {@code null} when nobody has chosen and the default applies
 */
public record StyleChoice(String symbol, TradingStyle style, Instant changedAt) {

  /** Validates the required fields. */
  public StyleChoice {
    Objects.requireNonNull(symbol, "symbol");
    Objects.requireNonNull(style, "style");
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
