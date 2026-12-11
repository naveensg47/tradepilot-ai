package ai.tradepilot.signal.filter;

import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.common.domain.TradingStyle;
import java.util.List;
import java.util.Set;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Big-picture check settings, bound from {@code tradepilot.signal.big-picture.*} (ADR-0033). A
 * trade of a listed style is taken only when every listed bigger candle size trends its way.
 *
 * @param enabled {@code false} (the default since ADR-0033 amendment 2) turns the check off; the
 *     badge is still shown
 * @param styles styles the check blocks; other styles only show the badge
 * @param timeframes bigger candle sizes to read, smallest first, for example {@code 1h, 4h}
 * @param fastEma fast moving average period
 * @param slowEma slow moving average period
 * @param candles closed candles loaded per size (the slow average needs several times its period)
 */
@ConfigurationProperties("tradepilot.signal.big-picture")
public record BigPictureSettings(
    @DefaultValue("false") boolean enabled,
    @DefaultValue("SCALP") Set<TradingStyle> styles,
    @DefaultValue({"1h", "4h"}) List<String> timeframes,
    @DefaultValue("20") int fastEma,
    @DefaultValue("50") int slowEma,
    @DefaultValue("250") int candles) {

  /** Validates the settings at startup. */
  public BigPictureSettings {
    styles = styles == null ? Set.of() : Set.copyOf(styles);
    timeframes = timeframes == null ? List.of() : List.copyOf(timeframes);
    timeframes.forEach(Timeframe::fromCode);
    if (fastEma < 2 || slowEma <= fastEma || candles < slowEma * 2) {
      throw new IllegalArgumentException(
          "Need 2 <= fastEma < slowEma and candles >= 2 x slowEma for the big-picture check");
    }
  }

  /** The defaults: on for Scalp, 1 hour and 4 hour candles, EMA 20 and 50. */
  public static BigPictureSettings defaults() {
    return new BigPictureSettings(
        true, Set.of(TradingStyle.SCALP), List.of("1h", "4h"), 20, 50, 250);
  }

  /** The candle sizes as timeframes. */
  public List<Timeframe> sizes() {
    return timeframes.stream().map(Timeframe::fromCode).toList();
  }

  /**
   * Tells whether the check may block a trade of this style.
   *
   * @param style the instrument's trading style
   * @return {@code true} when on and the style is listed
   */
  public boolean blocks(TradingStyle style) {
    return enabled && styles.contains(style);
  }
}
