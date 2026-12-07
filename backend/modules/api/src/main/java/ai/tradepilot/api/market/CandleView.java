package ai.tradepilot.api.market;

import ai.tradepilot.common.domain.Candle;

/**
 * JSON shape of one candle for charts. {@code time} is Unix seconds of the open, which is what the
 * chart library expects.
 *
 * @param time open time in Unix seconds
 * @param open opening price
 * @param high highest price
 * @param low lowest price
 * @param close closing price
 * @param volume traded volume
 */
public record CandleView(
    long time, String open, String high, String low, String close, String volume) {

  /** Converts a candle. */
  public static CandleView from(Candle c) {
    return new CandleView(
        c.openTime().getEpochSecond(),
        Decimals.text(c.open()),
        Decimals.text(c.high()),
        Decimals.text(c.low()),
        Decimals.text(c.close()),
        Decimals.text(c.volume()));
  }
}
