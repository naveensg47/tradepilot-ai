package ai.tradepilot.signal.decision;

import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.common.domain.TradingStyle;
import java.math.BigDecimal;
import java.util.Objects;

/**
 * The kind of trade a signal is (ADR-0114): a scalp, an intraday trade or a swing, with the chart
 * it was planned on. The AI picks it on each of its own reads; code checked the stop against that
 * chart's candle range, and the trade manager trails the trade and times it out on the same chart,
 * so a swing is not closed after two hours of 5 minute candles.
 *
 * @param style scalp, intraday or swing
 * @param timeframe the candle size the type is read on (5m, 15m or 1h by default)
 * @param atr that chart's average candle range at the entry, in price points
 */
public record TradeHorizon(TradingStyle style, Timeframe timeframe, BigDecimal atr) {

  /** Rejects a horizon without a style or chart. */
  public TradeHorizon {
    Objects.requireNonNull(style, "style");
    Objects.requireNonNull(timeframe, "timeframe");
  }
}
