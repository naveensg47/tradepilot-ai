package ai.tradepilot.signal.style;

import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.common.domain.TradingStyle;
import java.math.BigDecimal;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Reads the trade type (scalp, intraday or swing, ADR-0114) and the planned TP1-TP3 of signals in
 * one query, for the Trades page and the chart. Older signals have no stored type; theirs is worked
 * out from the candle size they were made on (5m scalp, 15m intraday, 1h swing by default), and
 * marked as such.
 */
@Repository
public class SignalTypes {

  private final JdbcClient jdbc;
  private final TradingStyleSettings styles;

  /**
   * Creates the reader.
   *
   * @param jdbc database access
   * @param styles each style's candle size, to work out the type of older signals
   */
  public SignalTypes(JdbcClient jdbc, TradingStyleSettings styles) {
    this.jdbc = jdbc;
    this.styles = styles;
  }

  /**
   * A signal's trade type and planned prices.
   *
   * @param style scalp, intraday or swing, or {@code null} when it cannot be told
   * @param inferred {@code true} when worked out from the candle size (signals before ADR-0114)
   * @param timeframe the chart the type is read on
   * @param entry the signal's planned entry
   * @param target1 TP1
   * @param target2 TP2, or {@code null}
   * @param target3 TP3, or {@code null}
   */
  public record SignalType(
      TradingStyle style,
      boolean inferred,
      Timeframe timeframe,
      BigDecimal entry,
      BigDecimal target1,
      BigDecimal target2,
      BigDecimal target3) {}

  /**
   * The type and planned prices of the signals behind some decisions.
   *
   * @param decisionIds decision (analysis run) ids
   * @return by decision id; decisions without a signal are left out
   */
  public Map<Long, SignalType> byDecision(Collection<Long> decisionIds) {
    if (decisionIds.isEmpty()) {
      return Map.of();
    }
    Map<Long, SignalType> found = new HashMap<>();
    jdbc.sql(
            """
            SELECT analysis_run_id, timeframe, trading_style, style_timeframe, entry_price,
              target1_price, target2_price, target3_price
            FROM signal WHERE analysis_run_id IN (:ids)
            """)
        .param("ids", List.copyOf(decisionIds))
        .query(rs -> {
          String stored = rs.getString("trading_style");
          String chart = rs.getString("style_timeframe");
          Timeframe frame = Timeframe.fromCode(chart != null ? chart : rs.getString("timeframe"));
          TradingStyle style = stored != null ? TradingStyle.valueOf(stored) : styleOn(frame);
          found.put(
              rs.getLong("analysis_run_id"),
              new SignalType(
                  style,
                  stored == null,
                  frame,
                  rs.getBigDecimal("entry_price"),
                  rs.getBigDecimal("target1_price"),
                  rs.getBigDecimal("target2_price"),
                  rs.getBigDecimal("target3_price")));
        });
    return found;
  }

  /** The style traded on this candle size, or {@code null} when none is. */
  private TradingStyle styleOn(Timeframe frame) {
    for (TradingStyle style : TradingStyle.values()) {
      if (styles.profile(style).candleSize() == frame) {
        return style;
      }
    }
    return null;
  }
}
