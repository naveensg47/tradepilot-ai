package ai.tradepilot.backtest.research.regime;

import ai.tradepilot.analysis.regime.MarketRegime;
import ai.tradepilot.common.strategy.PlaybookRegime;

/**
 * One regime label per candle as a {@code byte[]}, so the strategy search can mask signals by
 * market kind as fast as it replays them (ADR-0032).
 *
 * <p>Values: {@link #UNKNOWN} before the indicators settle, else {@code MarketRegime.ordinal() +
 * 1}. The label at index {@code i} uses only candles up to {@code i}, like the live pipeline at
 * that candle's close.
 */
public final class RegimeLabels {

  /** No label yet (warm-up). */
  public static final byte UNKNOWN = 0;

  private RegimeLabels() {}

  /**
   * Encodes a label.
   *
   * @param regime the classifier's label, or {@code null}
   * @return its code
   */
  public static byte code(MarketRegime regime) {
    return regime == null ? UNKNOWN : (byte) (regime.ordinal() + 1);
  }

  /**
   * Decodes a label.
   *
   * @param code a code from {@link #code}
   * @return the label, or {@code null} for {@link #UNKNOWN}
   */
  public static MarketRegime regime(byte code) {
    return code == UNKNOWN ? null : MarketRegime.values()[code - 1];
  }

  /**
   * The playbook slot of a label.
   *
   * @param code a code from {@link #code}
   * @return the slot, or {@code null} for chaotic or unknown markets
   */
  public static PlaybookRegime slot(byte code) {
    MarketRegime regime = regime(code);
    return regime == null ? null : PlaybookRegime.ofLabel(regime.name());
  }

  /**
   * The direction of a trend label.
   *
   * @param code a code from {@link #code}
   * @return {@code +1} trending up, {@code -1} trending down, {@code 0} otherwise
   */
  public static int trendDirection(byte code) {
    MarketRegime regime = regime(code);
    if (regime == MarketRegime.TRENDING_UP) {
      return 1;
    }
    return regime == MarketRegime.TRENDING_DOWN ? -1 : 0;
  }

  /**
   * Keeps only the signals of one playbook slot (ADR-0032).
   *
   * @param signals per candle {@code +1}, {@code -1} or {@code 0}
   * @param labels regime codes, same length
   * @param slot the market kind to keep
   * @param withTrendOnly in trending markets, also drop signals against the trend
   * @param tag value written for a kept signal's strength: {@code +tag} long, {@code -tag} short
   * @return a new signal array
   */
  public static byte[] mask(
      byte[] signals, byte[] labels, PlaybookRegime slot, boolean withTrendOnly, byte tag) {
    if (signals.length != labels.length) {
      throw new IllegalArgumentException("One label per signal is required");
    }
    byte[] out = new byte[signals.length];
    for (int i = 0; i < signals.length; i++) {
      byte s = signals[i];
      if (s == 0 || slot(labels[i]) != slot) {
        continue;
      }
      if (withTrendOnly && Integer.signum(s) != trendDirection(labels[i])) {
        continue;
      }
      out[i] = (byte) (s > 0 ? tag : -tag);
    }
    return out;
  }

  /**
   * Drops signals in choppy (chaotic) markets, which the live autopilot never trades (ADR-0015).
   *
   * @param signals per candle
   * @param labels regime codes, same length
   * @return a new signal array
   */
  public static byte[] calmOnly(byte[] signals, byte[] labels) {
    if (signals.length != labels.length) {
      throw new IllegalArgumentException("One label per signal is required");
    }
    byte[] out = new byte[signals.length];
    for (int i = 0; i < signals.length; i++) {
      out[i] = regime(labels[i]) == MarketRegime.CHAOTIC ? 0 : signals[i];
    }
    return out;
  }
}
